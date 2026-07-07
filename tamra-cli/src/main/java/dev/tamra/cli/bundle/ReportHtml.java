/*
 * Copyright 2026 The Tamra Authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package dev.tamra.cli.bundle;

import dev.tamra.core.chain.SealedEvent;
import dev.tamra.core.edict.Edict;
import dev.tamra.core.edict.EdictRule;
import dev.tamra.core.model.EventType;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Renders the minimal, readable {@code REPORT.html} embedded in a bundle: per-control event
 * counts, an event-type breakdown, the retention statement, and offline verification
 * instructions. No styling beyond legibility — an auditor opens it and understands the
 * evidence at a glance.
 */
final class ReportHtml {

    private ReportHtml() {}

    static String render(java.util.List<SealedEvent> events, Edict edict, BundleManifest manifest) {
        Map<String, Long> perControl = new LinkedHashMap<>();
        for (EdictRule rule : edict.rules()) {
            perControl.putIfAbsent(rule.control(), 0L);
        }
        Map<String, Long> perType = new TreeMap<>();
        for (SealedEvent sealed : events) {
            EventType type = sealed.event().eventType();
            perType.merge(type.name(), 1L, Long::sum);
            for (String control : edict.controlsFor(sealed.event())) {
                perControl.merge(control, 1L, Long::sum);
            }
        }

        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html>\n<html lang=\"en\"><head><meta charset=\"utf-8\">")
                .append("<title>Agent Tamrapatra — ").append(esc(edict.regulation().name())).append("</title></head><body>");
        html.append("<h1>Agent Tamrapatra</h1>");
        html.append("<p>Tamper-evident evidence for <strong>").append(esc(edict.regulation().name()))
                .append("</strong> (").append(esc(edict.regulation().reference())).append(").</p>");

        html.append("<h2>Summary</h2><ul>");
        html.append(li("Events", manifest.eventCount() + " (sequence " + manifest.firstSequence()
                + " to " + manifest.chainHeadSequence() + ")"));
        html.append(li("Window", esc(manifest.fromTimestamp()) + " to " + esc(manifest.toTimestamp())));
        html.append(li("Chain head hash", "<code>" + esc(manifest.chainHeadHash()) + "</code>"));
        html.append(li("Edict", esc(manifest.edictId()) + " v" + esc(manifest.edictVersion())));
        html.append(li("Generated", esc(manifest.createdAt())));
        html.append("</ul>");

        html.append("<h2>Coverage by control</h2><table border=\"1\" cellpadding=\"6\" cellspacing=\"0\">")
                .append("<tr><th>Control</th><th>Obligation</th><th>Events</th></tr>");
        for (EdictRule rule : edict.rules()) {
            html.append("<tr><td>").append(esc(rule.control())).append("</td><td>")
                    .append(esc(rule.title())).append("</td><td>")
                    .append(perControl.getOrDefault(rule.control(), 0L)).append("</td></tr>");
        }
        html.append("</table>");

        html.append("<h2>Events by type</h2><table border=\"1\" cellpadding=\"6\" cellspacing=\"0\">")
                .append("<tr><th>Event type</th><th>Count</th></tr>");
        perType.forEach((type, count) ->
                html.append("<tr><td>").append(esc(type)).append("</td><td>").append(count).append("</td></tr>"));
        html.append("</table>");

        if (edict.retention() != null) {
            html.append("<h2>Retention</h2><p>").append(esc(edict.retention().control())).append(": minimum ")
                    .append(edict.retention().minimumMonths()).append(" months. ")
                    .append(esc(edict.retention().description())).append("</p>");
        }

        html.append("<h2>Verify this bundle offline</h2>")
                .append("<p>Recompute the hash chain and check the signature with no network and no database:</p>")
                .append("<pre>tamra verify --bundle ").append(esc(bundleName(manifest))).append("</pre>")
                .append("<p>Or verify the checkpoint signature with plain openssl using the included ")
                .append("<code>public-key.pem</code> — see docs/verify-with-openssl.md.</p>");

        html.append("</body></html>");
        return html.toString();
    }

    private static String bundleName(BundleManifest manifest) {
        return manifest.edictId() + ".tamrapatra";
    }

    private static String li(String key, String value) {
        return "<li><strong>" + esc(key) + ":</strong> " + value + "</li>";
    }

    private static String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
