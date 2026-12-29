/*
    Copyright 2026 OpenMi-VESC

    This file is part of VESC Tool.

    VESC Tool is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.
*/

import QtQuick 2.10
import QtQuick.Controls 2.10
import QtQuick.Layouts 1.3
import Qt.labs.platform 1.1
import Qt.labs.settings 1.0 as QSettings

import Vedder.vesc.vescinterface 1.0
import Vedder.vesc.commands 1.0
import Vedder.vesc.utility 1.0
import Vedder.vesc.routemapitem 1.0

Item {
    id: mapPage
    property Commands mCommands: VescIf.commands()
    property bool pageActive: false
    property double lastSpeedKmh: 0
    property double lastTachoM: 0
    property string logFolder: StandardPaths.writableLocation(StandardPaths.DocumentsLocation) + "/logs"

    // Graphite neutral ramp (unslop: quiet chrome, heatmap carries color)
    readonly property color bgSurface: "#EB13161B"
    readonly property color bgRaised: "#FF1C2028"
    readonly property color hairline: "#1EFFFFFF"
    readonly property color inkPrimary: "#F3F4F6"
    readonly property color inkSecondary: "#9CA3AF"
    readonly property color inkMuted: "#6B7280"
    readonly property color accent: "#3B82F6"
    readonly property color recRed: "#DC2626"
    readonly property color fixGreen: "#10B981"

    QSettings.Settings {
        property alias path_rt_log: mapPage.logFolder
    }

    onPageActiveChanged: {
        if (pageActive) {
            routeMap.startGps(true)
        } else if (!routeMap.recording) {
            routeMap.startGps(false)
        }
    }

    Connections {
        target: mCommands
        function onValuesSetupReceived(values, mask) {
            lastSpeedKmh = Math.abs(values.speed) * 3.6
            lastTachoM = values.tachometer_abs
            routeMap.addLiveTelemetry(
                        lastSpeedKmh,
                        values.v_in,
                        values.current_in,
                        values.temp_mos,
                        values.watt_hours,
                        lastTachoM)
        }
        function onValuesReceived(values, mask) {
            routeMap.addLiveTelemetry(
                        lastSpeedKmh,
                        values.v_in,
                        values.current_in,
                        values.temp_mos,
                        values.watt_hours,
                        lastTachoM)
        }
    }

    RouteMapItem {
        id: routeMap
        anchors.fill: parent
    }

    // Touch pan & pinch zoom
    PinchArea {
        id: mapPinch
        anchors.fill: parent
        property real prevScale: 1.0

        onPinchStarted: prevScale = 1.0
        onPinchUpdated: {
            if (pinch.scale > 0.01 && prevScale > 0.01) {
                var dz = Math.log(pinch.scale / prevScale) / Math.LN2
                routeMap.zoomAt(dz, pinch.center.x, pinch.center.y)
                prevScale = pinch.scale
            }
            routeMap.panBy(pinch.center.x - pinch.previousCenter.x,
                           pinch.center.y - pinch.previousCenter.y)
        }

        MouseArea {
            anchors.fill: parent
            property real lastX: 0
            property real lastY: 0
            property bool dragging: false

            onPressed: { lastX = mouse.x; lastY = mouse.y; dragging = true }
            onPositionChanged: {
                if (dragging) {
                    routeMap.panBy(mouse.x - lastX, mouse.y - lastY)
                    lastX = mouse.x
                    lastY = mouse.y
                }
            }
            onReleased: dragging = false
            onWheel: routeMap.zoomAt(wheel.angleDelta.y > 0 ? 0.6 : -0.6, wheel.x, wheel.y)
        }
    }

    // Top bar: metric selector + live GPS satellite speed instrument
    ColumnLayout {
        anchors.top: parent.top
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.margins: 12
        spacing: 8
        z: 5

        // Metric selector strip (4px grid, nested radius 12 -> 8)
        Rectangle {
            Layout.fillWidth: true
            height: 40
            radius: 12
            color: bgSurface
            border.color: hairline
            border.width: 1

            RowLayout {
                anchors.fill: parent
                anchors.margins: 4
                spacing: 4

                Repeater {
                    model: ["Speed", "Power", "Current", "Tmos", "Wh/km"]
                    Rectangle {
                        Layout.fillWidth: true
                        Layout.fillHeight: true
                        radius: 8
                        color: routeMap.heatMode === index ? bgRaised : "transparent"
                        border.color: routeMap.heatMode === index ? "#33FFFFFF" : "transparent"
                        border.width: 1
                        Text {
                            anchors.centerIn: parent
                            text: modelData
                            color: routeMap.heatMode === index ? inkPrimary : inkSecondary
                            font.pixelSize: 12
                            font.weight: routeMap.heatMode === index ? Font.Medium : Font.Normal
                        }
                        MouseArea {
                            anchors.fill: parent
                            onClicked: routeMap.heatMode = index
                        }
                    }
                }

                Rectangle {
                    Layout.preferredWidth: 48
                    Layout.fillHeight: true
                    radius: 8
                    color: "transparent"
                    border.color: hairline
                    border.width: 1
                    Text {
                        anchors.centerIn: parent
                        text: routeMap.mapStyle === 0 ? "Dark" : "Light"
                        color: inkSecondary
                        font.pixelSize: 11
                        font.weight: Font.Medium
                    }
                    MouseArea {
                        anchors.fill: parent
                        onClicked: routeMap.mapStyle = (routeMap.mapStyle === 0 ? 1 : 0)
                    }
                }
            }
        }

        // Compact satellite speed readout + live status
        RowLayout {
            Layout.fillWidth: true
            spacing: 8

            Rectangle {
                height: 52
                implicitWidth: gpsSpeedRow.implicitWidth + 24
                radius: 12
                color: bgSurface
                border.color: hairline
                border.width: 1

                RowLayout {
                    id: gpsSpeedRow
                    anchors.centerIn: parent
                    spacing: 12

                    RowLayout {
                        spacing: 4
                        Text {
                            text: routeMap.gpsSpeedKmh.toFixed(1)
                            color: inkPrimary
                            font.family: "monospace"
                            font.pixelSize: 22
                            font.weight: Font.DemiBold
                        }
                        ColumnLayout {
                            spacing: 0
                            Text {
                                text: "km/h"
                                color: inkSecondary
                                font.pixelSize: 11
                            }
                            Text {
                                text: "GPS"
                                color: inkMuted
                                font.pixelSize: 10
                            }
                        }
                    }

                    Rectangle {
                        width: 1
                        height: 28
                        color: hairline
                    }

                    ColumnLayout {
                        spacing: 0
                        Text {
                            text: "ESC " + routeMap.escSpeedKmh.toFixed(1)
                            color: inkSecondary
                            font.family: "monospace"
                            font.pixelSize: 12
                        }
                        RowLayout {
                            spacing: 6
                            Rectangle {
                                width: 6
                                height: 6
                                radius: 3
                                color: routeMap.recording ? recRed : (routeMap.hasGpsFix ? fixGreen : inkMuted)
                            }
                            Text {
                                text: routeMap.hasGpsFix ? ("±" + Math.round(routeMap.gpsAccuracyM) + " m") : "No fix"
                                color: inkMuted
                                font.family: "monospace"
                                font.pixelSize: 11
                            }
                        }
                    }
                }
            }

            Item { Layout.fillWidth: true }
        }
    }

    // Right map controls (quiet 40x40 rounded-10 buttons on 4px grid)
    ColumnLayout {
        anchors.right: parent.right
        anchors.verticalCenter: parent.verticalCenter
        anchors.rightMargin: 12
        spacing: 8
        z: 5

        Repeater {
            model: [
                { lbl: "+", act: "in" },
                { lbl: "−", act: "out" },
                { lbl: "◎", act: "gps" },
                { lbl: "⤢", act: "fit" },
                { lbl: "✕", act: "clr" }
            ]
            Rectangle {
                width: 40
                height: 40
                radius: 10
                color: (modelData.act === "gps" && routeMap.followGps) ? bgRaised : bgSurface
                border.color: (modelData.act === "gps" && routeMap.followGps) ? accent : hairline
                border.width: 1
                Text {
                    anchors.centerIn: parent
                    text: modelData.lbl
                    color: (modelData.act === "gps" && routeMap.followGps) ? accent : inkPrimary
                    font.pixelSize: 17
                    font.weight: Font.Medium
                }
                MouseArea {
                    anchors.fill: parent
                    onClicked: {
                        if (modelData.act === "in") routeMap.zoomAt(1.0, routeMap.width * 0.5, routeMap.height * 0.5)
                        else if (modelData.act === "out") routeMap.zoomAt(-1.0, routeMap.width * 0.5, routeMap.height * 0.5)
                        else if (modelData.act === "gps") routeMap.centerOnGps()
                        else if (modelData.act === "fit") routeMap.fitTrack()
                        else if (modelData.act === "clr") routeMap.clearTrack()
                    }
                }
            }
        }
    }

    // Bottom instrument dock (12px outer margin, 12px padding, 8px spacing, nested 12->8 radii)
    Rectangle {
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.bottom: parent.bottom
        anchors.margins: 12
        height: bottomCol.implicitHeight + 24
        radius: 12
        color: bgSurface
        border.color: hairline
        border.width: 1
        z: 5

        ColumnLayout {
            id: bottomCol
            anchors.fill: parent
            anchors.margins: 12
            spacing: 12

            // Heatmap scale bar + quiet status
            RowLayout {
                Layout.fillWidth: true
                spacing: 8

                Text {
                    text: routeMap.legendMin
                    color: inkSecondary
                    font.family: "monospace"
                    font.pixelSize: 11
                }

                // 5-stop discrete-smooth scale (QtQuick 2.10 safe, zero Gradient.Horizontal crash)
                Row {
                    spacing: 0
                    Rectangle { width: 20; height: 6; radius: 3; color: "#3B82F6" }
                    Rectangle { width: 20; height: 6; color: "#06B6D4" }
                    Rectangle { width: 20; height: 6; color: "#10B981" }
                    Rectangle { width: 20; height: 6; color: "#F59E0B" }
                    Rectangle { width: 20; height: 6; radius: 3; color: "#EF4444" }
                }

                Text {
                    text: routeMap.legendMax + " " + routeMap.legendUnit
                    color: inkSecondary
                    font.family: "monospace"
                    font.pixelSize: 11
                }

                Text {
                    Layout.fillWidth: true
                    text: routeMap.statusMessage
                    color: inkMuted
                    font.pixelSize: 11
                    elide: Text.ElideRight
                    horizontalAlignment: Text.AlignRight
                }
            }

            // 4 aligned tabular telemetry stats (sentence case, quiet labels)
            RowLayout {
                Layout.fillWidth: true
                spacing: 8

                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 2
                    Text { text: "Distance"; color: inkMuted; font.pixelSize: 11 }
                    Text { text: routeMap.distanceKm.toFixed(2) + " km"; color: inkPrimary; font.family: "monospace"; font.pixelSize: 14; font.weight: Font.Medium }
                }
                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 2
                    Text { text: "Economy"; color: inkMuted; font.pixelSize: 11 }
                    Text { text: routeMap.avgWhPerKm.toFixed(1) + " Wh/km"; color: inkPrimary; font.family: "monospace"; font.pixelSize: 14; font.weight: Font.Medium }
                }
                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 2
                    Text { text: "Peak"; color: inkMuted; font.pixelSize: 11 }
                    Text { text: routeMap.maxSpeedKmh.toFixed(1) + " km/h"; color: inkPrimary; font.family: "monospace"; font.pixelSize: 14; font.weight: Font.Medium }
                }
                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 2
                    Text { text: "MOSFET"; color: inkMuted; font.pixelSize: 11 }
                    Text { text: routeMap.maxTempMos.toFixed(0) + " °C"; color: inkPrimary; font.family: "monospace"; font.pixelSize: 14; font.weight: Font.Medium }
                }
            }

            // One primary action (off-white or recording red) + one quiet secondary action
            RowLayout {
                Layout.fillWidth: true
                spacing: 8

                Rectangle {
                    Layout.fillWidth: true
                    height: 40
                    radius: 8
                    color: routeMap.recording ? recRed : inkPrimary
                    Text {
                        anchors.centerIn: parent
                        text: routeMap.recording ? "Stop recording" : "Record route"
                        color: routeMap.recording ? inkPrimary : "#111317"
                        font.pixelSize: 13
                        font.weight: Font.DemiBold
                    }
                    MouseArea {
                        anchors.fill: parent
                        onClicked: {
                            if (!routeMap.recording) {
                                if (VescIf.isPortConnected() && !VescIf.isRtLogOpen()) {
                                    if (VescIf.openRtLogFile(mapPage.logFolder)) {
                                        Utility.startGnssForegroundService()
                                        VescIf.setWakeLock(true)
                                    }
                                }
                                routeMap.recording = true
                            } else {
                                routeMap.recording = false
                                if (VescIf.isRtLogOpen()) {
                                    VescIf.closeRtLogFile()
                                    Utility.stopGnssForegroundService()
                                    if (!VescIf.useWakeLock()) {
                                        VescIf.setWakeLock(false)
                                    }
                                    VescIf.emitStatusMessage("Route and CSV saved", true)
                                }
                            }
                        }
                    }
                }

                Rectangle {
                    Layout.fillWidth: true
                    height: 40
                    radius: 8
                    color: bgRaised
                    border.color: hairline
                    border.width: 1
                    Text {
                        anchors.centerIn: parent
                        text: "Open CSV"
                        color: inkPrimary
                        font.pixelSize: 13
                        font.weight: Font.Medium
                    }
                    MouseArea {
                        anchors.fill: parent
                        onClicked: {
                            if (Utility.requestFilePermission()) {
                                csvPicker.folder = mapPage.logFolder
                                csvPicker.visible = true
                                csvPicker.enabled = true
                            } else {
                                VescIf.emitMessageDialog("File Permissions",
                                                         "Unable to request file system permission.",
                                                         false, false)
                            }
                        }
                    }
                }
            }
        }
    }

    FilePicker {
        id: csvPicker
        anchors.fill: parent
        showDotAndDotDot: true
        nameFilters: "*.csv"
        visible: false
        enabled: false
        z: 20

        onFileSelected: {
            visible = false
            enabled = false
            var fullPath = currentFolder().toString() + "/" + fileName
            routeMap.loadCsvFile(fullPath)
        }
    }
}
