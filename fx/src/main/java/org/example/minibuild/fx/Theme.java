package org.example.minibuild.fx;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** A data URI keeps the stylesheet in both Maven and MiniBuild's class-only JARs. */
final class Theme {
    private Theme() {}

    private static final String CSS = """
        .root {
            -fx-font-family: "SansSerif"; -fx-font-size: 14px; -fx-base: #ffffff; -fx-background: #f3f6fa;
            -fx-accent: #2158ba; -fx-focus-color: #5388d8; -fx-faint-focus-color: transparent;
        }
        .label { -fx-text-fill: #1b2c46; }
        .header { -fx-background-color: #132944; -fx-padding: 15 24; }
        .header .label { -fx-text-fill: #d0e3f1; }
        .header .brand { -fx-font-size: 21; -fx-font-weight: bold; -fx-text-fill: white; }
        .mark { -fx-fill: transparent; -fx-stroke: #6ae3c3; -fx-stroke-width: 2.3; }
        .controls { -fx-padding: 18 24; }
        .controls .label, .caption { -fx-font-size: 12; -fx-font-weight: bold; -fx-text-fill: #50647d; }
        .button, .text-field, .combo-box {
            -fx-background-color: white; -fx-background-radius: 6; -fx-border-radius: 6;
            -fx-border-color: #c2cede; -fx-pref-height: 36;
        }
        .button { -fx-cursor: hand; -fx-padding: 0 18; -fx-font-weight: bold; -fx-text-fill: #203c62; }
        .button:hover, .combo-box:hover { -fx-background-color: #edf4ff; }
        .button:focused, .text-field:focused, .combo-box:focused { -fx-border-color: #3873d5; }
        .button.browse { -fx-padding: 0 10; }
        .button.primary { -fx-background-color: #2158ba; -fx-text-fill: white; -fx-border-color: transparent; }
        .button.primary:hover, .button.primary:focused { -fx-background-color: #143e8a; }
        .tab-pane > .tab-header-area { -fx-padding: 0 24; }
        .tab-pane > .tab-header-area > .tab-header-background { -fx-background-color: #f3f6fa; }
        .tab { -fx-background-color: transparent; -fx-padding: 7 15 11; -fx-border-width: 0 0 3; -fx-border-color: transparent; }
        .tab .tab-label { -fx-text-fill: #546784; -fx-font-weight: bold; }
        .tab:selected { -fx-border-color: #2158ba; }
        .tab:selected .tab-label { -fx-text-fill: #2158ba; }
        .split-pane { -fx-padding: 1 0 0; -fx-background-color: #d9e1eb; }
        .split-pane-divider { -fx-padding: 0 1; -fx-background-color: #d9e1eb; }
        .tree-header { -fx-padding: 14 20; -fx-background-color: white; }
        .tree-header > .label { -fx-text-fill: #617590; -fx-font-size: 12; }
        .heading, .tree-header > .heading { -fx-font-size: 16; -fx-font-weight: bold; -fx-text-fill: #1b2c46; }
        .tree-view { -fx-padding: 0 10 10; -fx-background-color: white; }
        .tree-cell { -fx-padding: 0 8; -fx-background-color: white; -fx-background-radius: 5; }
        .tree-cell:filled:hover { -fx-background-color: #f3f7fc; }
        .tree-cell:filled:selected { -fx-background-color: #e4eeff; }
        .tree-cell:filled:selected .arrow { -fx-background-color: #2158ba; }
        .tree-cell > .tree-disclosure-node { -fx-translate-y: 8; }
        .tree-cell .label { -fx-font-size: 14; }
        .module-icon { -fx-fill: #d5e6ff; -fx-stroke: #3369b7; -fx-stroke-width: 1.4; }
        .library-icon { -fx-fill: transparent; -fx-stroke: #526681; -fx-stroke-width: 1.4; }
        .conflicts, .omitted { -fx-background-color: #ffedce; -fx-text-fill: #8c4509; }
        .conflicts { -fx-border-color: transparent; -fx-pref-height: 27; -fx-padding: 0 9; -fx-font-size: 12; }
        .conflicts:hover { -fx-background-color: #ffdfab; }
        .selected-version { -fx-background-color: #d4f6e9; -fx-text-fill: #09634e; }
        .request .label.selected-version, .request .label.omitted, .tree-cell .omitted, .tree-cell .selected-version {
            -fx-font-size: 12; -fx-font-weight: bold; -fx-padding: 3 8; -fx-background-radius: 5;
        }
        .scroll-pane, .scroll-pane > .viewport { -fx-background-color: #f8fafd; -fx-padding: 0; }
        .details { -fx-padding: 20; -fx-spacing: 10; }
        .title { -fx-font-size: 23; -fx-font-weight: bold; -fx-padding: 0 0 8; }
        .muted, .hint { -fx-text-fill: #536981; }
        .hint { -fx-padding: 20; }
        .request { -fx-background-color: white; -fx-border-color: #d5e0ee; -fx-padding: 14; -fx-background-radius: 7; -fx-border-radius: 7; }
        .request.current { -fx-border-color: #6293df; -fx-background-color: #f0f6ff; }
        .path { -fx-font-weight: bold; -fx-text-fill: #284771; }
        .spinner { -fx-pref-height: 36; }
        .timeline-header, .log-toolbar {
            -fx-background-color: white; -fx-padding: 12 20; -fx-border-width: 0 0 1;
            -fx-border-color: #dde5f0;
        }
        .timeline-header .button { -fx-padding: 0 7; -fx-pref-height: 26; -fx-font-size: 15; }
        .timeline-header #overlap { -fx-font-size: 12; -fx-text-fill: #2158ba; }
        .timeline-header .outcome {
            -fx-padding: 4 10; -fx-font-size: 12; -fx-font-weight: bold; -fx-background-radius: 12;
        }
        .outcome.succeeded { -fx-background-color: #d4f6e9; -fx-text-fill: #09634e; }
        .outcome.running { -fx-background-color: #deebff; -fx-text-fill: #204fb0; }
        .outcome.skipped { -fx-background-color: #e9eef5; -fx-text-fill: #495e79; }
        .outcome.failed, .build-error { -fx-background-color: #ffe4e8; -fx-text-fill: #a82438; }
        .outcome.blocked { -fx-background-color: #ffedce; -fx-text-fill: #8c4509; }
        .build-error { -fx-padding: 10 20; }
        .tick, .lane { -fx-text-fill: #50647d; -fx-font-size: 12; }
        .grid-rule { -fx-background-color: #dce5ef; }
        .task-bar {
            -fx-text-fill: white; -fx-font-size: 12; -fx-padding: 0; -fx-border-color: transparent;
            -fx-border-radius: 4; -fx-background-radius: 4;
        }
        .task-bar.succeeded { -fx-background-color: #087864; }
        .task-bar.running { -fx-background-color: #2761c9; }
        .task-bar.failed { -fx-background-color: #bc3349; }
        .task-bar:hover, .task-bar:focused { -fx-border-color: #122641; -fx-border-width: 2; }
        .log-toolbar .toggle-button {
            -fx-background-color: #eef2f8; -fx-text-fill: #425874; -fx-padding: 7 16;
            -fx-cursor: hand; -fx-font-weight: bold;
        }
        .log-toolbar .toggle-button:selected { -fx-background-color: #2158ba; -fx-text-fill: white; }
        .build-details .table-view { -fx-padding: 0; -fx-background-color: white; -fx-font-size: 13; }
        .build-details .column-header { -fx-background-color: #edf2f9; -fx-pref-height: 32; }
        .build-details .column-header .label { -fx-text-fill: #475e7d; -fx-alignment: center-left; -fx-padding: 0 12; }
        .build-details .table-cell { -fx-padding: 0 12; -fx-alignment: center-left; -fx-border-color: transparent; }
        .build-details .table-row-cell:even { -fx-background-color: #f8fafd; }
        .build-details .table-row-cell:filled:selected { -fx-background-color: #2158ba; }
        """;

    static final String STYLESHEET = "data:text/css;base64,"
            + Base64.getEncoder().encodeToString(CSS.getBytes(StandardCharsets.UTF_8));
}
