package com.loguard.processing.notify;

import com.loguard.common.Env;
import com.loguard.processing.alert.AlertRaised;
import jakarta.annotation.Resource;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

import java.util.Date;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Sends one email per NEW alert (guide 11.4).
 *
 * @ObservesAsync: runs on a separate thread after RuleEngine fired AlertRaised, so a slow or broken
 * mail server never slows down log processing.
 * The mail session java:jboss/mail/Default is pointed at MailHog (mailhog:1025) by configure.cli;
 * read the emails at http://localhost:8025.
 *
 * Configuration: ALERT_EMAIL_TO (default soc@loguard.local), UI_BASE_URL (default http://localhost:8080).
 */
@ApplicationScoped
public class EmailNotifier {

    private static final Logger LOG = Logger.getLogger(EmailNotifier.class.getName());
    static final String FROM = "loguard@loguard.local";

    @Resource(lookup = "java:jboss/mail/Default")
    Session mail;

    private final String to = Env.get("ALERT_EMAIL_TO", "soc@loguard.local");
    private final String uiBaseUrl = Env.get("UI_BASE_URL", "http://localhost:8080");

    void onAlert(@ObservesAsync AlertRaised alert) {
        String subject = subject(alert);
        try {
            MimeMessage message = new MimeMessage(mail);
            message.setFrom(new InternetAddress(FROM));
            message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(to));
            message.setSubject(subject, "UTF-8");
            message.setText(body(alert, uiBaseUrl), "UTF-8");
            message.setSentDate(new Date());
            Transport.send(message);
            LOG.info("Alert email sent to " + to + ": " + subject);
        } catch (MessagingException | RuntimeException e) {
            // the alert is already saved: a failed email is logged, never retried
            LOG.log(Level.WARNING, "Could not send the email for alert #" + alert.alertId(), e);
        }
    }

    /** e.g. "[LogGuard][HIGH] Brute force from 203.0.113.66" */
    static String subject(AlertRaised a) {
        return "[LogGuard][" + a.severity() + "] " + a.title();
    }

    static String body(AlertRaised a, String uiBaseUrl) {
        StringBuilder sb = new StringBuilder()
                .append("LogGuard raised a new alert.\n\n")
                .append("Rule:      ").append(a.ruleType()).append('\n')
                .append("Severity:  ").append(a.severity()).append('\n')
                .append("Title:     ").append(a.title()).append('\n');
        if (a.sourceIp() != null) {
            sb.append("Source IP: ").append(a.sourceIp()).append('\n');
        }
        if (a.username() != null) {
            sb.append("User:      ").append(a.username()).append('\n');
        }
        if (a.service() != null) {
            sb.append("Service:   ").append(a.service()).append('\n');
        }
        sb.append("Events:    ").append(a.eventCount()).append('\n')
          .append("Window:    ").append(a.windowStart()).append(" -> ").append(a.windowEnd()).append(" (UTC)\n")
          .append("Details:   ").append(a.details()).append("\n\n")
          .append("Open the alert: ").append(uiBaseUrl).append("/alert.html?id=").append(a.alertId()).append('\n');
        return sb.toString();
    }
}
