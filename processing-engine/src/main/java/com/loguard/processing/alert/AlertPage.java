package com.loguard.processing.alert;

import java.util.List;

/** One page of the alert list: the items plus what the UI needs for pagination. page starts at 0. */
public record AlertPage(List<AlertView> items, int page, int size, long total) {
}
