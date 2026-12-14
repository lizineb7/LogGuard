package com.loguard.processing.report;

import com.lowagie.text.BadElementException;
import com.lowagie.text.Chunk;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfContentByte;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfTemplate;
import com.lowagie.text.pdf.PdfWriter;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Draws the security report as a PDF (OpenPDF). Plain Java: no database, no server,
 * so it can be unit-tested with a hand-made ReportData.
 * Only built-in fonts are used, so text is cleaned to Latin-1 (see clean()).
 *
 * Layout: header, "Needs attention", executive summary (4 cards), alerts per hour (chart), alert breakdown,
 * top sources, the alerts table, incident highlights. Every section title is kept on the same page as its
 * content, and the footer says "Page N of M".
 */
public class ReportPdfWriter {

    private static final Color BRAND = new Color(0x1F, 0x3A, 0x5F);
    private static final Color GRID = new Color(0xC8, 0xCE, 0xD6);
    private static final Color HEAD_BG = new Color(0xE8, 0xEC, 0xF2);
    private static final Color BOX_BG = new Color(0xF4, 0xF6, 0xF9);
    private static final Color DANGER = new Color(0xB3, 0x20, 0x2A);
    private static final Color ATTN_BG = new Color(0xFD, 0xF0, 0xC9);
    private static final Color ATTN_BORDER = new Color(0xF0, 0xD8, 0x8A);
    private static final Color ATTN_FG = new Color(0x6E, 0x4A, 0x00);

    private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA, 22, Font.BOLD, BRAND);
    private static final Font H2 = FontFactory.getFont(FontFactory.HELVETICA, 13, Font.BOLD, BRAND);
    private static final Font BODY = FontFactory.getFont(FontFactory.HELVETICA, 9, Font.NORMAL, Color.DARK_GRAY);
    private static final Font BODY_BOLD = FontFactory.getFont(FontFactory.HELVETICA, 9, Font.BOLD, Color.DARK_GRAY);
    private static final Font ATTN = FontFactory.getFont(FontFactory.HELVETICA, 9, Font.NORMAL, ATTN_FG);
    private static final Font ATTN_BOLD = FontFactory.getFont(FontFactory.HELVETICA, 9, Font.BOLD, ATTN_FG);
    private static final Font SMALL = FontFactory.getFont(FontFactory.HELVETICA, 8, Font.NORMAL, Color.GRAY);
    private static final Font SMALL_ITALIC = FontFactory.getFont(FontFactory.HELVETICA, 8, Font.ITALIC, Color.GRAY);
    private static final Font TAG = FontFactory.getFont(FontFactory.HELVETICA, 8, Font.BOLD, Color.DARK_GRAY);
    private static final Font CELL = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, Font.NORMAL, Color.DARK_GRAY);
    private static final Font CELL_BOLD = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, Font.BOLD, Color.DARK_GRAY);
    private static final Font BIG = FontFactory.getFont(FontFactory.HELVETICA, 22, Font.BOLD, BRAND);
    private static final Font BIG_DANGER = FontFactory.getFont(FontFactory.HELVETICA, 22, Font.BOLD, DANGER);
    private static final Font MONO = FontFactory.getFont(FontFactory.COURIER, 7.5f, Font.NORMAL, Color.DARK_GRAY);
    private static final Font MONO_HIT = FontFactory.getFont(FontFactory.COURIER, 7.5f, Font.BOLD, DANGER);
    private static final Font MONO_MORE = FontFactory.getFont(FontFactory.COURIER, 7.5f, Font.ITALIC, Color.GRAY);

    /** Stacked in this order in the chart (LOW at the bottom). */
    static final String[] SEVERITIES = {"LOW", "MEDIUM", "HIGH", "CRITICAL"};
    private static final Color[] SEVERITY_BARS = {
            new Color(0x9A, 0xA8, 0xB8), new Color(0xE8, 0xC2, 0x3A), new Color(0xE0, 0x7B, 0x2C), new Color(0xC0, 0x39, 0x2B)};

    /** "Needs attention": a service above this 5xx rate (with enough requests) gets its own line. */
    static final double HIGH_ERROR_RATE = 5.0;
    static final long MIN_REQUESTS_FOR_RATE = 50;

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter MINUTE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneOffset.UTC);

    public byte[] write(ReportData d) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 36, 36, 36, 44);
        try {
            PdfWriter writer = PdfWriter.getInstance(doc, out);
            writer.setPageEvent(new Footer("LogGuard security report  ·  " + MINUTE.format(d.params.from())
                    + " to " + MINUTE.format(d.params.to()) + " UTC  ·  generated by " + clean(d.generatedBy, 40)));
            doc.addTitle("LogGuard security report");
            doc.addAuthor("LogGuard");
            doc.addCreator("LogGuard");
            doc.open();

            header(doc, d);
            needsAttention(doc, d);
            summary(doc, d);
            chart(doc, writer, d);
            breakdowns(doc, d);
            topSources(doc, d);
            alertTable(doc, d);
            incidents(doc, d);
        } catch (DocumentException e) {
            throw new IllegalStateException("Cannot build the PDF report", e);
        } finally {
            if (doc.isOpen()) {
                doc.close();
            }
        }
        return out.toByteArray();
    }

    // ---------------------------------------------------------------- sections

    private void header(Document doc, ReportData d) throws DocumentException {
        doc.add(new Paragraph("LogGuard security report", TITLE));
        Paragraph period = new Paragraph("Period (UTC): " + time(d.params.from()) + "  to  " + time(d.params.to())
                + "   (" + periodLabel(d.params.from(), d.params.to(), d.generatedAt) + ")", BODY_BOLD);
        period.setSpacingBefore(2);
        doc.add(period);
        doc.add(new Paragraph("Filters: services = ALL, severity = " + label(d.params.severity())
                + ", status = " + label(d.params.status()), BODY));
        doc.add(new Paragraph("Generated by " + clean(d.generatedBy, 60) + " on " + time(d.generatedAt) + " UTC", BODY));
    }

    /** A few sentences built from the data with simple rules (see attentionLines). */
    private void needsAttention(Document doc, ReportData d) throws DocumentException {
        List<String> lines = attentionLines(d);
        boolean warn = d.openAlerts > 0 || worstService(d) != null;
        PdfPCell box = new PdfPCell();
        box.setBackgroundColor(warn ? ATTN_BG : BOX_BG);
        box.setBorderColor(warn ? ATTN_BORDER : GRID);
        box.setPadding(8);
        box.setPaddingTop(4);
        Font bold = warn ? ATTN_BOLD : BODY_BOLD;
        Font text = warn ? ATTN : BODY;
        box.addElement(new Paragraph("Needs attention", bold));
        for (String line : lines) {
            Paragraph p = new Paragraph();
            p.add(new Chunk("-  ", bold));
            p.add(new Chunk(clean(line, 600), text));
            p.setIndentationLeft(8);
            p.setFirstLineIndent(-8);
            p.setSpacingBefore(2);
            box.addElement(p);
        }
        doc.add(block(null, box, 10));
    }

    private void summary(Document doc, ReportData d) throws DocumentException {
        PdfPTable t = new PdfPTable(4);
        t.setWidthPercentage(100);
        t.addCell(bigNumber(String.valueOf(d.totalAlerts), BIG, "Alerts in the period", d.openAlerts + " still open"));
        String highest = d.highestSeverity == null ? "none" : d.highestSeverity;
        t.addCell(bigNumber(highest, "CRITICAL".equals(d.highestSeverity) ? BIG_DANGER : BIG,
                "Highest severity seen", highestSeverityLine(d)));
        t.addCell(bigNumber(grouped(d.totalLogs), BIG, "Logs received", grouped(d.requests) + " HTTP requests"));
        t.addCell(bigNumber(percent(d.errorRatePercent()), BIG, "HTTP error rate (5xx)",
                grouped(d.serverErrors) + " server errors"));
        doc.add(block("Executive summary", t, 12));
    }

    /** Alerts per hour (per 6 hours or per day for long periods), stacked by severity. Drawn by hand: no library. */
    private void chart(Document doc, PdfWriter writer, ReportData d) throws DocumentException {
        if (d.alertTimes.isEmpty()) {
            return;
        }
        Buckets b = buckets(d.alertTimes, d.params.from(), d.params.to());
        int n = b.counts().length;
        int max = 0;
        for (int[] c : b.counts()) {
            max = Math.max(max, sum(c));
        }
        int step = niceStep(max);
        int top = Math.max(step, (max + step - 1) / step * step);

        BaseFont bf = helvetica();
        float w = doc.right() - doc.left();
        float h = 110;
        float left = 22;
        float bottom = 16;
        float plotH = h - bottom - 10;
        float plotW = w - left - 140;
        float slot = plotW / n;
        float bar = slot * 0.62f;
        PdfTemplate tpl = writer.getDirectContent().createTemplate(w, h);

        tpl.setLineWidth(0.4f);
        for (int v = 0; v <= top; v += step) {
            float y = bottom + plotH * v / top;
            tpl.setColorStroke(GRID);
            tpl.moveTo(left, y);
            tpl.lineTo(left + plotW, y);
            tpl.stroke();
            text(tpl, bf, String.valueOf(v), left - 4, y - 2.5f, Element.ALIGN_RIGHT, Color.GRAY);
        }
        DateTimeFormatter fmt = b.labelFormat();
        float labelWidth = bf.getWidthPoint(fmt.format(b.start()), 6.5f) + 6;
        int every = Math.max(1, (int) Math.ceil(labelWidth / slot));
        for (int i = 0; i < n; i++) {
            float x = left + i * slot + (slot - bar) / 2;
            float y = bottom;
            for (int s = 0; s < SEVERITIES.length; s++) {
                int count = b.counts()[i][s];
                if (count > 0) {
                    float bh = plotH * count / top;
                    tpl.setColorFill(SEVERITY_BARS[s]);
                    tpl.rectangle(x, y, bar, bh);
                    tpl.fill();
                    y += bh;
                }
            }
            int total = sum(b.counts()[i]);
            if (total > 0 && slot >= 9) {
                text(tpl, bf, String.valueOf(total), x + bar / 2, y + 2, Element.ALIGN_CENTER, Color.DARK_GRAY);
            }
            if (i % every == 0) {
                text(tpl, bf, fmt.format(b.start().plus(b.step().multipliedBy(i))), x + bar / 2, 4,
                        Element.ALIGN_CENTER, Color.GRAY);
            }
        }
        float lx = left + plotW + 24;
        for (int s = SEVERITIES.length - 1; s >= 0; s--) {
            float ly = bottom + plotH - (SEVERITIES.length - 1 - s) * 14 - 8;
            tpl.setColorFill(SEVERITY_BARS[s]);
            tpl.rectangle(lx, ly, 8, 8);
            tpl.fill();
            text(tpl, bf, SEVERITIES[s], lx + 12, ly + 1, Element.ALIGN_LEFT, Color.DARK_GRAY);
        }
        text(tpl, bf, b.caption(), lx, bottom - 12, Element.ALIGN_LEFT, Color.GRAY);

        PdfPCell c = noBorder();
        try {
            c.addElement(Image.getInstance(tpl));
        } catch (BadElementException e) {
            throw new IllegalStateException(e);
        }
        doc.add(block(b.title(), c, 10));
    }

    private void breakdowns(Document doc, ReportData d) throws DocumentException {
        PdfPTable outer = columns();
        outer.addCell(nested(table("By status", new String[]{"Status", "Count"}, new float[]{3, 1}, countRows(d.byStatus), null)));
        outer.addCell(nested(table("By severity", new String[]{"Severity", "Count"}, new float[]{3, 1}, countRows(d.bySeverity), null)));
        outer.addCell(nested(table("By rule", new String[]{"Rule", "Count"}, new float[]{3, 1}, countRows(d.byRule), null)));
        doc.add(block("Alert breakdown", outer, 12));
    }

    private void topSources(Document doc, ReportData d) throws DocumentException {
        List<String[]> ips = new ArrayList<>();
        for (ReportData.IpRow r : d.topFailedIps) {
            ips.add(new String[]{clean(r.ip(), 40), grouped(r.users()), grouped(r.failed()),
                    r.alertId() == null ? "-" : "#" + r.alertId()});
        }
        String ipNote = (d.failedIpCount > d.topFailedIps.size() ? "Showing " + d.topFailedIps.size() + " of "
                + d.failedIpCount + " IPs. " : "") + "1 user = brute force, many = credential stuffing.";

        List<String[]> services = new ArrayList<>();
        for (ReportData.ServiceRow r : d.logsByService) {
            services.add(new String[]{clean(r.service(), 40), grouped(r.logs()),
                    d.totalLogs == 0 ? "-" : percent(100.0 * r.logs() / d.totalLogs),
                    r.requests() == 0 ? "-" : percent(r.errorRatePercent())});
        }
        ReportData.ServiceRow worst = highestRate(d);
        String serviceNote = worst == null ? null : "Highest 5xx rate: " + clean(worst.service(), 40) + ".";

        String eventNote = d.demoMarkers == 0 ? null
                : "Demo markers SIM_INCIDENT_* (" + grouped(d.demoMarkers) + " events) not shown.";

        PdfPTable outer = columns();
        outer.addCell(nested(table("Top IPs with failed logins", new String[]{"IP address", "Users tried", "Failed", "Alert"},
                new float[]{3.2f, 1.6f, 1.2f, 1f}, ips, d.topFailedIps.isEmpty() ? null : ipNote)));
        outer.addCell(nested(table("Log volume per service", new String[]{"Service", "Logs", "Share", "5xx rate"},
                new float[]{2.6f, 1.4f, 1.1f, 1.2f}, services, serviceNote)));
        outer.addCell(nested(table("Top event types", new String[]{"Event", "Count"}, new float[]{3, 1},
                countRows(d.topEvents), eventNote)));
        doc.add(block("Top sources (from the logs)", outer, 12));
    }

    /** No new page: the table follows the sections above; its title and column row repeat on every page. */
    private void alertTable(Document doc, ReportData d) throws DocumentException {
        if (d.alerts.isEmpty()) {
            PdfPCell c = noBorder();
            c.addElement(new Paragraph("No alerts in this period.", BODY));
            doc.add(block("Alerts", c, 12));
            return;
        }
        String[] head = {"Id", "Created (UTC)", "Rule", "Severity", "Status", "Source", "Events", "Last seen (UTC)",
                "Title", "Handled by"};
        PdfPTable t = new PdfPTable(new float[]{3.5f, 11f, 11f, 7.5f, 8.5f, 11f, 5f, 11f, 24f, 7.5f});
        t.setWidthPercentage(100);
        t.setSpacingBefore(12);
        PdfPCell title = noBorder();
        title.setColspan(head.length);
        title.setPaddingBottom(6);
        title.addElement(new Paragraph("Alerts", H2));
        t.addCell(title);
        for (String h : head) {
            t.addCell(headCell(h, "Events".equals(h) ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT));
        }
        t.setHeaderRows(2);
        for (ReportData.AlertRow a : d.alerts) {
            t.addCell(cell(String.valueOf(a.id()), CELL, null, Element.ALIGN_LEFT));
            t.addCell(cell(time(a.createdAt()), CELL, null, Element.ALIGN_LEFT));
            t.addCell(cell(clean(a.rule(), 24), CELL, null, Element.ALIGN_LEFT));
            t.addCell(cell(clean(a.severity(), 12), CELL_BOLD, severityColor(a.severity()), Element.ALIGN_LEFT));
            t.addCell(cell(clean(a.status(), 16), CELL, null, Element.ALIGN_LEFT));
            t.addCell(cell(clean(a.source(), 30), CELL, null, Element.ALIGN_LEFT));
            t.addCell(cell(String.valueOf(a.eventCount()), CELL, null, Element.ALIGN_RIGHT));
            t.addCell(cell(time(a.lastSeen()), CELL, null, Element.ALIGN_LEFT));
            t.addCell(cell(clean(a.title(), 120), CELL, null, Element.ALIGN_LEFT));
            t.addCell(cell(clean(a.acknowledgedBy(), 20), CELL, null, Element.ALIGN_LEFT));
        }
        doc.add(t);
        if (d.alertsTruncated) {
            Paragraph note = new Paragraph("(truncated) Showing the first " + d.alerts.size() + " of "
                    + d.totalAlerts + " alerts. Narrow the period or add a filter to see the rest.", SMALL);
            note.setSpacingBefore(4);
            doc.add(note);
        }
    }

    /** Each incident is one block that is never split over two pages; the section title travels with the first. */
    private void incidents(Document doc, ReportData d) throws DocumentException {
        if (d.incidents.isEmpty()) {
            return;
        }
        boolean first = true;
        for (ReportData.Incident in : d.incidents) {
            ReportData.AlertRow a = in.alert();
            PdfPCell c = noBorder();
            if (first) {
                Paragraph h = new Paragraph("Incident highlights (most severe alerts)", H2);
                h.setSpacingAfter(2);
                c.addElement(h);
            }
            Paragraph title = new Paragraph();
            title.add(new Chunk("#" + a.id() + "  ", BODY_BOLD));
            title.add(new Chunk(" " + clean(a.severity(), 12) + " ", TAG)
                    .setBackground(severityColor(a.severity()), 1, 2, 1, 2));
            title.add(new Chunk("   " + clean(a.rule(), 24) + "  -  " + clean(a.title(), 120), BODY_BOLD));
            title.setSpacingBefore(8);
            c.addElement(title);

            Paragraph meta = new Paragraph("When (UTC): " + when(in) + "   |   source: " + clean(a.source(), 30)
                    + "   |   " + clean(handling(a, d.generatedAt), 120), SMALL);
            meta.setSpacingBefore(1);
            c.addElement(meta);
            String meaning = meaning(in);
            if (meaning != null) {
                c.addElement(new Paragraph(clean(meaning, 200), SMALL_ITALIC));
            }
            if (in.logLines().isEmpty()) {
                c.addElement(new Paragraph("(no related log lines found)", SMALL));
            }
            for (String line : in.logLines()) {
                Paragraph p = new Paragraph(clean(line, 150),
                        line.contains(ReportQueries.LOGIN_SUCCESS) ? MONO_HIT : MONO);
                p.setIndentationLeft(8);
                c.addElement(p);
            }
            String more = moreLine(in);
            if (more != null) {
                Paragraph p = new Paragraph(more, MONO_MORE);
                p.setIndentationLeft(8);
                c.addElement(p);
            }
            PdfPTable one = new PdfPTable(1);
            one.setWidthPercentage(100);
            one.setKeepTogether(true);
            one.setSpacingBefore(first ? 14 : 0);
            one.addCell(c);
            doc.add(one);
            first = false;
        }
        Paragraph note = new Paragraph("Login incidents list login events only. A successful login after failed ones "
                + "is shown in red.", SMALL_ITALIC);
        note.setSpacingBefore(8);
        doc.add(note);
    }

    // ---------------------------------------------------------------- texts built from the data (unit-tested)

    /**
     * The "Needs attention" lines: what is still OPEN (critical first), suspicious logins (change the password),
     * brute-force IPs not blocked yet, open error bursts and latency spikes, and a service with many 5xx errors.
     */
    static List<String> attentionLines(ReportData d) {
        List<String> out = new ArrayList<>();
        if (d.totalAlerts == 0) {
            out.add("No alerts in this period.");
        } else if (d.params.status() != null && !"OPEN".equals(d.params.status().name())) {
            out.add("This report only covers " + d.params.status().name() + " alerts (status filter), "
                    + "so alerts still open are not listed.");
        } else if (d.openAlerts == 0) {
            out.add("No alert is still OPEN: all " + d.totalAlerts + " alerts of the period are acknowledged or resolved.");
        } else {
            List<ReportData.AlertRow> critical = open(d, a -> "CRITICAL".equals(a.severity()));
            out.add(plural(d.openAlerts, "alert") + (d.openAlerts == 1 ? " is" : " are") + " still OPEN"
                    + (critical.isEmpty() ? "" : ", " + critical.size() + " of them CRITICAL: " + ids(critical)) + ".");

            List<ReportData.AlertRow> suspicious = open(d, a -> "SUSPICIOUS_LOGIN".equals(a.rule()));
            if (!suspicious.isEmpty()) {
                Set<String> users = new LinkedHashSet<>();
                suspicious.forEach(a -> {
                    if (a.username() != null && !a.username().isBlank()) {
                        users.add(a.username());
                    }
                });
                String accounts = users.isEmpty() ? "the accounts involved and change their passwords"
                        : users.size() == 1 ? "the " + users.iterator().next() + " account and change its password"
                        : "the accounts " + and(new ArrayList<>(users)) + " and change their passwords";
                out.add(plural(suspicious.size(), "suspicious login") + " still OPEN (" + ids(suspicious)
                        + "): wrong passwords, then the right one from the same IP. Check " + accounts + ".");
            }

            List<ReportData.AlertRow> brute = open(d, a -> "BRUTE_FORCE".equals(a.rule()));
            if (!brute.isEmpty()) {
                List<ReportData.AlertRow> notBlocked = brute.stream().filter(a -> !d.isBlocked(a.source())).toList();
                int blocked = brute.size() - notBlocked.size();
                if (notBlocked.isEmpty()) {
                    out.add("The " + plural(brute.size(), "brute-force source") + " still OPEN "
                            + (brute.size() == 1 ? "is" : "are") + " already blocked (" + ids(brute)
                            + "): the alerts can be resolved.");
                } else {
                    out.add(plural(notBlocked.size(), "brute-force source") + " still OPEN and not blocked ("
                            + ids(notBlocked) + "): candidates for an IP block (\"Block this IP\" on the alert page)."
                            + (blocked == 0 ? "" : " " + blocked + " other" + (blocked == 1 ? " is" : "s are")
                            + " already blocked."));
                }
            }
            serviceAlerts(out, open(d, a -> "ERROR_BURST".equals(a.rule())), "error burst");
            serviceAlerts(out, open(d, a -> "LATENCY_SPIKE".equals(a.rule())), "latency spike");
        }
        ReportData.ServiceRow worst = worstService(d);
        if (worst != null) {
            out.add(worst.service() + " answers " + percent(worst.errorRatePercent())
                    + " of its HTTP requests with a server error (5xx).");
        }
        return out;
    }

    private static void serviceAlerts(List<String> out, List<ReportData.AlertRow> list, String what) {
        if (list.isEmpty()) {
            return;
        }
        List<String> parts = new ArrayList<>();
        for (ReportData.AlertRow a : list) {
            parts.add("#" + a.id() + " on " + a.source());
        }
        out.add(plural(list.size(), what) + " still OPEN: " + and(parts) + ".");
    }

    private static List<ReportData.AlertRow> open(ReportData d, Predicate<ReportData.AlertRow> test) {
        return d.stillOpen.stream().filter(test).toList();
    }

    /** The service with the highest 5xx rate, when it is high enough to be worth a line in "Needs attention". */
    static ReportData.ServiceRow worstService(ReportData d) {
        ReportData.ServiceRow worst = highestRate(d);
        return worst != null && worst.requests() >= MIN_REQUESTS_FOR_RATE
                && worst.errorRatePercent() >= HIGH_ERROR_RATE ? worst : null;
    }

    private static ReportData.ServiceRow highestRate(ReportData d) {
        ReportData.ServiceRow worst = null;
        for (ReportData.ServiceRow r : d.logsByService) {
            if (r.serverErrors() > 0 && (worst == null || r.errorRatePercent() > worst.errorRatePercent())) {
                worst = r;
            }
        }
        return worst;
    }

    /** Under "Highest severity seen": "3 critical alerts, 3 still open". */
    static String highestSeverityLine(ReportData d) {
        if (d.highestSeverity == null) {
            return "no alerts";
        }
        String line = plural(d.highestSeverityCount, d.highestSeverity.toLowerCase(Locale.ROOT) + " alert");
        boolean openShown = d.params.status() == null || "OPEN".equals(d.params.status().name());
        return openShown ? line + ", " + d.highestSeverityOpen + " still open" : line;
    }

    /** "2026-12-13 01:50:02, 5 events within 1 s" or "2026-12-13 01:49:57 to 01:49:59 (2 s), 12 events". */
    static String when(ReportData.Incident in) {
        int events = in.alert().eventCount();
        Duration span = Duration.between(in.windowStart(), in.windowEnd());
        if (span.getSeconds() < 1) {
            return time(in.windowStart()) + ", " + plural(events, "event") + " within 1 s";
        }
        boolean sameDay = in.windowStart().truncatedTo(java.time.temporal.ChronoUnit.DAYS)
                .equals(in.windowEnd().truncatedTo(java.time.temporal.ChronoUnit.DAYS));
        return time(in.windowStart()) + " to " + (sameDay ? CLOCK.format(in.windowEnd()) : time(in.windowEnd()))
                + " (" + duration(span) + "), " + plural(events, "event");
    }

    /** "OPEN for 18 h 29 min, not handled yet", "acknowledged by bob after 4 min, not resolved yet", ... */
    static String handling(ReportData.AlertRow a, Instant now) {
        String by = a.acknowledgedBy() == null ? "" : " by " + a.acknowledgedBy();
        switch (a.status()) {
            case "OPEN":
                return "OPEN for " + duration(Duration.between(a.createdAt(), now)) + ", not handled yet";
            case "ACKNOWLEDGED":
                return "acknowledged" + by + (a.acknowledgedAt() == null ? ""
                        : " after " + duration(Duration.between(a.createdAt(), a.acknowledgedAt()))) + ", not resolved yet";
            case "RESOLVED":
                return "resolved" + (a.resolvedAt() == null ? ""
                        : " after " + duration(Duration.between(a.createdAt(), a.resolvedAt())))
                        + (a.acknowledgedBy() == null ? "" : ", handled by " + a.acknowledgedBy());
            default:
                return a.status();
        }
    }

    /** One sentence that says what the incident means, by rule. */
    static String meaning(ReportData.Incident in) {
        ReportData.AlertRow a = in.alert();
        switch (a.rule()) {
            case "SUSPICIOUS_LOGIN":
                return "Several wrong passwords, then the right one from the same IP: the "
                        + (a.username() == null ? "" : a.username() + " ") + "account may be compromised.";
            case "BRUTE_FORCE":
                if (in.distinctUsers() > 1) {
                    return in.distinctUsers() + " different user names from one IP: credential stuffing "
                            + "(a list of leaked or common accounts).";
                }
                return in.distinctUsers() == 1 ? "Many wrong passwords for one account from one IP: brute force."
                        : "Many failed logins from one IP: brute force.";
            case "ERROR_BURST":
                return "Many server errors on " + a.source() + " in a short time. The application errors are shown.";
            case "LATENCY_SPIKE":
                return "Requests on " + a.source() + " became slow. The slowest ones are shown.";
            default:
                return null;
        }
    }

    /** "... 7 more login events" under the lines, when not all matching lines are shown. */
    static String moreLine(ReportData.Incident in) {
        long more = in.matchingLines() - in.logLines().size();
        if (more <= 0) {
            return null;
        }
        String rule = in.alert().rule();
        String what = ReportQueries.isLoginRule(rule) ? (more == 1 ? "login event" : "login events")
                : more == 1 ? "matching log line" : "matching log lines";
        return "... " + grouped(more) + " more " + what + ("LATENCY_SPIKE".equals(rule) ? " (faster ones)" : "");
    }

    /** "45 s", "12 min", "18 h 29 min", "2 d 3 h". */
    static String duration(Duration dur) {
        long s = Math.max(0, dur.getSeconds());
        if (s < 60) {
            return s + " s";
        }
        long min = s / 60;
        if (min < 60) {
            return min + " min" + (min < 10 && s % 60 != 0 ? " " + s % 60 + " s" : "");
        }
        long h = min / 60;
        if (h < 24) {
            return h + " h" + (min % 60 == 0 ? "" : " " + min % 60 + " min");
        }
        return h / 24 + " d" + (h % 24 == 0 ? "" : " " + h % 24 + " h");
    }

    /** "last 24 hours" when the period ends now, else its length: "24 hours", "7 days", "90 min". */
    static String periodLabel(Instant from, Instant to, Instant now) {
        long minutes = Duration.between(from, to).toMinutes();
        String length;
        if (minutes % (24 * 60) == 0) {
            long days = minutes / (24 * 60);
            length = days == 1 ? "24 hours" : days + " days";
        } else if (minutes % 60 == 0) {
            length = plural(minutes / 60, "hour");
        } else {
            length = duration(Duration.between(from, to));
        }
        boolean endsNow = now != null && Math.abs(Duration.between(to, now).getSeconds()) < 120;
        return endsNow ? "last " + length : length;
    }

    // ---------------------------------------------------------------- chart buckets (unit-tested)

    /**
     * Alerts counted per time slot and severity. The slot is 1 hour up to 48 hours, 6 hours up to 7 days,
     * otherwise 1 day; slots start on a round UTC time (20:00, 18:00, midnight).
     */
    record Buckets(Instant start, Duration step, int[][] counts) {
        String title() {
            return step.toHours() == 1 ? "Alerts per hour" : step.toHours() == 6 ? "Alerts per 6 hours" : "Alerts per day";
        }

        String caption() {
            return step.toHours() == 1 ? "UTC hour the alert was created" : step.toHours() == 6
                    ? "UTC time the alert was created" : "UTC day the alert was created";
        }

        DateTimeFormatter labelFormat() {
            String pattern = step.toHours() == 1 ? "HH'h'" : step.toHours() == 6 ? "dd/MM HH'h'" : "dd/MM";
            return DateTimeFormatter.ofPattern(pattern).withZone(ZoneOffset.UTC);
        }
    }

    static Buckets buckets(List<ReportData.AlertPoint> points, Instant from, Instant to) {
        Duration span = Duration.between(from, to);
        Duration step = span.compareTo(Duration.ofHours(48)) <= 0 ? Duration.ofHours(1)
                : span.compareTo(Duration.ofDays(7)) <= 0 ? Duration.ofHours(6) : Duration.ofDays(1);
        long stepS = step.getSeconds();
        long startS = Math.floorDiv(from.getEpochSecond(), stepS) * stepS;
        int n = (int) Math.max(1, (to.getEpochSecond() - startS + stepS - 1) / stepS);
        int[][] counts = new int[n][SEVERITIES.length];
        for (ReportData.AlertPoint p : points) {
            long i = Math.floorDiv(p.createdAt().getEpochSecond() - startS, stepS);
            int s = List.of(SEVERITIES).indexOf(p.severity());
            if (i >= 0 && i < n && s >= 0) {
                counts[(int) i][s]++;
            }
        }
        return new Buckets(Instant.ofEpochSecond(startS), step, counts);
    }

    /** Distance between the chart's grid lines: 1, 2, 5, 10, 20, 50 ... so that there are about 4 of them. */
    static int niceStep(int max) {
        double raw = max / 4.0;
        for (int magnitude = 1; ; magnitude *= 10) {
            for (int m : new int[]{1, 2, 5}) {
                if (m * magnitude >= raw) {
                    return m * magnitude;
                }
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    /** A section title and its content in one table that is never split across pages. */
    private static PdfPTable block(String title, PdfPCell content, float spacingBefore) {
        PdfPTable wrap = new PdfPTable(1);
        wrap.setWidthPercentage(100);
        wrap.addCell(content);
        return block(title, wrap, spacingBefore);
    }

    private static PdfPTable block(String title, PdfPTable content, float spacingBefore) {
        PdfPTable box = new PdfPTable(1);
        box.setWidthPercentage(100);
        box.setKeepTogether(true);
        box.setSpacingBefore(spacingBefore);
        PdfPCell c = noBorder();
        if (title != null) {
            Paragraph p = new Paragraph(title, H2);
            p.setSpacingAfter(6);
            c.addElement(p);
        }
        c.addElement(content);
        box.addCell(c);
        return box;
    }

    private static PdfPTable columns() {
        PdfPTable t = new PdfPTable(3);
        t.setWidthPercentage(100);
        return t;
    }

    private static PdfPCell nested(PdfPTable inner) {
        PdfPCell c = new PdfPCell(inner);
        c.setBorder(Rectangle.NO_BORDER);
        c.setPaddingRight(8);
        return c;
    }

    private static List<String[]> countRows(List<ReportData.Count> counts) {
        List<String[]> rows = new ArrayList<>();
        for (ReportData.Count c : counts) {
            rows.add(new String[]{clean(c.key(), 40), grouped(c.count())});
        }
        return rows;
    }

    /** A titled table; every column but the first is right-aligned (numbers). note = grey line under it. */
    private static PdfPTable table(String title, String[] heads, float[] widths, List<String[]> rows, String note) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        PdfPCell head = new PdfPCell(new Phrase(title, BODY_BOLD));
        head.setColspan(heads.length);
        head.setBackgroundColor(HEAD_BG);
        head.setBorderColor(GRID);
        head.setPadding(4);
        t.addCell(head);
        for (int i = 0; i < heads.length; i++) {
            t.addCell(headCell(heads[i], i == 0 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT));
        }
        if (rows.isEmpty()) {
            PdfPCell none = cell("(no data)", SMALL, null, Element.ALIGN_LEFT);
            none.setColspan(heads.length);
            t.addCell(none);
        }
        for (String[] r : rows) {
            for (int i = 0; i < r.length; i++) {
                t.addCell(cell(r[i], CELL, null, i == 0 ? Element.ALIGN_LEFT : Element.ALIGN_RIGHT));
            }
        }
        if (note != null) {
            PdfPCell n = new PdfPCell(new Phrase(note, SMALL_ITALIC));
            n.setColspan(heads.length);
            n.setBorder(Rectangle.NO_BORDER);
            n.setPaddingTop(3);
            t.addCell(n);
        }
        return t;
    }

    private static PdfPCell bigNumber(String big, Font font, String label, String sub) {
        PdfPCell c = new PdfPCell();
        c.addElement(new Paragraph(clean(big, 14), font));
        c.addElement(new Paragraph(label, BODY_BOLD));
        c.addElement(new Paragraph(sub, SMALL));
        c.setBackgroundColor(BOX_BG);
        c.setBorderColor(GRID);
        c.setPadding(8);
        return c;
    }

    private static PdfPCell headCell(String text, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, CELL_BOLD));
        c.setBackgroundColor(HEAD_BG);
        c.setBorderColor(GRID);
        c.setPadding(3);
        c.setHorizontalAlignment(align);
        return c;
    }

    private static PdfPCell cell(String text, Font font, Color background, int align) {
        PdfPCell c = new PdfPCell(new Phrase(text, font));
        c.setBorderColor(GRID);
        c.setPadding(3);
        c.setHorizontalAlignment(align);
        if (background != null) {
            c.setBackgroundColor(background);
        }
        return c;
    }

    private static PdfPCell noBorder() {
        PdfPCell c = new PdfPCell();
        c.setBorder(Rectangle.NO_BORDER);
        c.setPadding(0);
        return c;
    }

    private static void text(PdfTemplate t, BaseFont bf, String s, float x, float y, int align, Color color) {
        t.beginText();
        t.setFontAndSize(bf, 6.5f);
        t.setColorFill(color);
        t.showTextAligned(align, s, x, y, 0);
        t.endText();
    }

    private static BaseFont helvetica() {
        try {
            return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
        } catch (DocumentException | IOException e) {
            throw new IllegalStateException("The built-in Helvetica font is not available", e);
        }
    }

    private static Color severityColor(String severity) {
        if (severity == null) {
            return null;
        }
        switch (severity) {
            case "CRITICAL":
                return new Color(0xF4, 0xC7, 0xC3);
            case "HIGH":
                return new Color(0xFB, 0xD9, 0xB5);
            case "MEDIUM":
                return new Color(0xFF, 0xF1, 0xB8);
            default:
                return new Color(0xE3, 0xE8, 0xEE);
        }
    }

    private static int sum(int[] values) {
        int total = 0;
        for (int v : values) {
            total += v;
        }
        return total;
    }

    /** "#18, #15 and #11"; after 8 ids: "#1, ..., #8 and 4 more". */
    static String ids(List<ReportData.AlertRow> alerts) {
        List<String> parts = new ArrayList<>();
        for (ReportData.AlertRow a : alerts) {
            parts.add("#" + a.id());
        }
        return and(parts);
    }

    private static String and(List<String> parts) {
        final int max = 8;
        if (parts.size() > max) {
            return String.join(", ", parts.subList(0, max)) + " and " + (parts.size() - max) + " more";
        }
        if (parts.size() <= 1) {
            return String.join("", parts);
        }
        return String.join(", ", parts.subList(0, parts.size() - 1)) + " and " + parts.get(parts.size() - 1);
    }

    private static String plural(long n, String word) {
        return n + " " + word + (n == 1 ? "" : "s");
    }

    private static String label(Object filter) {
        return filter == null ? "ALL" : filter.toString();
    }

    private static String time(Instant t) {
        return t == null ? "-" : TIME.format(t);
    }

    private static String grouped(long n) {
        return String.format(Locale.ROOT, "%,d", n);
    }

    private static String percent(double value) {
        return String.format(Locale.ROOT, "%.1f%%", value);
    }

    /**
     * The built-in PDF fonts only know Latin-1. Logs can contain anything (an attacker controls
     * some of it), so control characters become spaces, other characters become '?', and long
     * values are cut. This keeps one strange log line from breaking the layout.
     */
    static String clean(String s, int max) {
        if (s == null || s.isEmpty()) {
            return "-";
        }
        StringBuilder sb = new StringBuilder(Math.min(s.length(), max) + 3);
        for (int i = 0; i < s.length() && sb.length() < max; i++) {
            char ch = s.charAt(i);
            if (ch < 32 || ch == 127 || (ch >= 128 && ch < 160)) {
                sb.append(' ');
            } else if (ch > 255) {
                sb.append('?');
            } else {
                sb.append(ch);
            }
        }
        if (s.length() > max) {
            sb.append("...");
        }
        return sb.toString();
    }

    /** Bottom of every page: the period and who generated it on the left, "Page N of M" on the right. */
    private static class Footer extends PdfPageEventHelper {
        private final String left;
        private PdfTemplate total;
        private BaseFont bf;

        Footer(String left) {
            this.left = left;
        }

        @Override
        public void onOpenDocument(PdfWriter writer, Document document) {
            bf = helvetica();
            total = writer.getDirectContent().createTemplate(30, 10);
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            PdfContentByte cb = writer.getDirectContent();
            float y = document.bottom() - 18;
            String right = "Page " + writer.getPageNumber() + " of ";
            float rw = bf.getWidthPoint(right, 8);
            float x = document.right() - rw - 14;
            cb.beginText();
            cb.setFontAndSize(bf, 8);
            cb.setColorFill(Color.GRAY);
            cb.showTextAligned(Element.ALIGN_LEFT, left, document.left(), y, 0);
            cb.showTextAligned(Element.ALIGN_LEFT, right, x, y, 0);
            cb.endText();
            cb.addTemplate(total, x + rw, y);
        }

        @Override
        public void onCloseDocument(PdfWriter writer, Document document) {
            total.beginText();
            total.setFontAndSize(bf, 8);
            total.setColorFill(Color.GRAY);
            total.showTextAligned(Element.ALIGN_LEFT, String.valueOf(writer.getPageNumber() - 1), 0, 0, 0);
            total.endText();
        }
    }
}
