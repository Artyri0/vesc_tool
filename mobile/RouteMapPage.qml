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
import QtQuick.Controls.Material 2.2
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

    // Native VESC Tool Material Dark palette
    readonly property color vescPanel: "#EB262626"
    readonly property color vescBorder: "#3A3A3A"
    readonly property color vescAccent: "#2a82da"
    readonly property color vescText: "#FFFFFF"
    readonly property color vescTextDim: "#B0B0B0"
    readonly property color vescTextMuted: "#888888"
    readonly property color vescRed: "#D32F2F"
    readonly property color vescGreen: "#4CAF50"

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

    // Map canvas + gesture layer (explicit z: 1, strictly below UI overlays z: 10)
    Item {
        anchors.fill: parent
        z: 1

        RouteMapItem {
            id: routeMap
            anchors.fill: parent
        }

        PinchArea {
            id: mapPinch
            anchors.fill: parent
            property real prevScale: 1.0
            property real prevAngle: 0.0

            onPinchStarted: {
                prevScale = 1.0
                prevAngle = pinch.angle
            }
            onPinchUpdated: {
                if (pinch.scale > 0.01 && prevScale > 0.01) {
                    var dz = Math.log(pinch.scale / prevScale) / Math.LN2
                    routeMap.zoomAt(dz, pinch.center.x, pinch.center.y)
                    prevScale = pinch.scale
                }
                var dAng = pinch.angle - prevAngle
                if (Math.abs(dAng) > 0.3 && Math.abs(dAng) < 45.0) {
                    routeMap.rotateBy(dAng)
                    prevAngle = pinch.angle
                }
                routeMap.panBy(pinch.center.x - pinch.previousCenter.x,
                               pinch.center.y - pinch.previousCenter.y)
            }

            MouseArea {
                anchors.fill: parent
                preventStealing: true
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
    }

    // Top native VESC Tool bar: heatmap tabs + map layer toggle + GPS speed readout
    ColumnLayout {
        anchors.top: parent.top
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.margins: 8
        spacing: 8
        z: 10

        Rectangle {
            Layout.fillWidth: true
            height: 38
            radius: 4
            color: vescPanel
            border.color: vescBorder
            border.width: 1

            RowLayout {
                anchors.fill: parent
                spacing: 0

                Repeater {
                    model: ["Speed", "Power", "A", "Tmos", "Wh/km"]
                    Item {
                        Layout.fillWidth: true
                        Layout.fillHeight: true

                        Text {
                            anchors.centerIn: parent
                            text: modelData
                            color: routeMap.heatMode === index ? vescAccent : vescTextDim
                            font.pixelSize: 12
                            font.weight: routeMap.heatMode === index ? Font.Medium : Font.Normal
                        }

                        Rectangle {
                            anchors.left: parent.left
                            anchors.right: parent.right
                            anchors.bottom: parent.bottom
                            height: 2
                            color: vescAccent
                            visible: routeMap.heatMode === index
                        }

                        MouseArea {
                            anchors.fill: parent
                            onClicked: routeMap.heatMode = index
                        }
                    }
                }

                Rectangle {
                    width: 1
                    Layout.fillHeight: true
                    Layout.topMargin: 6
                    Layout.bottomMargin: 6
                    color: vescBorder
                }

                Item {
                    Layout.preferredWidth: 54
                    Layout.fillHeight: true
                    Text {
                        anchors.centerIn: parent
                        text: routeMap.mapStyle === 0 ? "OSM" : (routeMap.mapStyle === 1 ? "Dark" : "Sat")
                        color: vescText
                        font.pixelSize: 12
                    }
                    MouseArea {
                        anchors.fill: parent
                        onClicked: routeMap.mapStyle = (routeMap.mapStyle + 1) % 3
                    }
                }
            }
        }

        // Compact native GPS vs ESC speed readout
        RowLayout {
            Layout.fillWidth: true
            spacing: 8

            Rectangle {
                height: 48
                implicitWidth: speedRow.implicitWidth + 20
                radius: 4
                color: vescPanel
                border.color: vescBorder
                border.width: 1

                RowLayout {
                    id: speedRow
                    anchors.centerIn: parent
                    spacing: 12

                    RowLayout {
                        spacing: 4
                        Text {
                            text: routeMap.gpsSpeedKmh.toFixed(1)
                            color: vescText
                            font.family: "monospace"
                            font.pixelSize: 20
                            font.weight: Font.Medium
                        }
                        ColumnLayout {
                            spacing: 0
                            Text { text: "km/h"; color: vescTextDim; font.pixelSize: 10 }
                            Text { text: "GPS"; color: vescAccent; font.pixelSize: 10; font.weight: Font.Medium }
                        }
                    }

                    Rectangle {
                        width: 1
                        height: 26
                        color: vescBorder
                    }

                    ColumnLayout {
                        spacing: 0
                        Text {
                            text: "ESC " + routeMap.escSpeedKmh.toFixed(1)
                            color: vescTextDim
                            font.family: "monospace"
                            font.pixelSize: 12
                        }
                        RowLayout {
                            spacing: 5
                            Rectangle {
                                width: 6
                                height: 6
                                radius: 3
                                color: routeMap.recording ? vescRed : (routeMap.hasGpsFix ? vescGreen : vescTextMuted)
                            }
                            Text {
                                text: routeMap.hasGpsFix ? ("±" + Math.round(routeMap.gpsAccuracyM) + " м") : "Поиск GPS"
                                color: vescTextMuted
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

    // Right map controls: explicit solid dark backgrounds (100% readable on light OSM & Dark)
    ColumnLayout {
        anchors.right: parent.right
        anchors.verticalCenter: parent.verticalCenter
        anchors.rightMargin: 8
        spacing: 6
        z: 10

        Button {
            Layout.preferredWidth: 50
            Layout.preferredHeight: 38
            text: "+"
            padding: 0
            background: Rectangle { radius: 4; color: parent.down ? "#3A3A3A" : "#EE262626"; border.color: "#555555"; border.width: 1 }
            contentItem: Text { text: parent.text; color: "#FFFFFF"; font.pixelSize: 18; font.bold: true; horizontalAlignment: Text.AlignHCenter; verticalAlignment: Text.AlignVCenter }
            onClicked: routeMap.zoomAt(1.0, routeMap.width * 0.5, routeMap.height * 0.5)
        }

        Button {
            Layout.preferredWidth: 50
            Layout.preferredHeight: 38
            text: "-"
            padding: 0
            background: Rectangle { radius: 4; color: parent.down ? "#3A3A3A" : "#EE262626"; border.color: "#555555"; border.width: 1 }
            contentItem: Text { text: parent.text; color: "#FFFFFF"; font.pixelSize: 18; font.bold: true; horizontalAlignment: Text.AlignHCenter; verticalAlignment: Text.AlignVCenter }
            onClicked: routeMap.zoomAt(-1.0, routeMap.width * 0.5, routeMap.height * 0.5)
        }

        Button {
            Layout.preferredWidth: 50
            Layout.preferredHeight: 38
            text: "GPS"
            padding: 0
            background: Rectangle { radius: 4; color: routeMap.followGps ? vescAccent : (parent.down ? "#3A3A3A" : "#EE262626"); border.color: routeMap.followGps ? vescAccent : "#555555"; border.width: 1 }
            contentItem: Text { text: parent.text; color: "#FFFFFF"; font.pixelSize: 11; font.bold: true; horizontalAlignment: Text.AlignHCenter; verticalAlignment: Text.AlignVCenter }
            onClicked: routeMap.centerOnGps()
        }

        Button {
            Layout.preferredWidth: 50
            Layout.preferredHeight: 38
            text: routeMap.autoRotate ? "Курс" : "N"
            padding: 0
            background: Rectangle { radius: 4; color: routeMap.autoRotate ? vescAccent : (parent.down ? "#3A3A3A" : "#EE262626"); border.color: routeMap.autoRotate ? vescAccent : "#555555"; border.width: 1 }
            contentItem: Text { text: parent.text; color: "#FFFFFF"; font.pixelSize: 11; font.bold: true; horizontalAlignment: Text.AlignHCenter; verticalAlignment: Text.AlignVCenter }
            onClicked: routeMap.resetNorth()
        }

        Button {
            Layout.preferredWidth: 50
            Layout.preferredHeight: 38
            visible: routeMap.pointCount > 0
            text: "Весь"
            padding: 0
            background: Rectangle { radius: 4; color: parent.down ? "#3A3A3A" : "#EE262626"; border.color: "#555555"; border.width: 1 }
            contentItem: Text { text: parent.text; color: "#FFFFFF"; font.pixelSize: 11; horizontalAlignment: Text.AlignHCenter; verticalAlignment: Text.AlignVCenter }
            onClicked: routeMap.fitTrack()
        }

        Button {
            Layout.preferredWidth: 50
            Layout.preferredHeight: 38
            visible: routeMap.pointCount > 0
            text: "Очист"
            padding: 0
            background: Rectangle { radius: 4; color: parent.down ? "#5A2222" : "#EE3A1E1E"; border.color: "#AA4444"; border.width: 1 }
            contentItem: Text { text: parent.text; color: "#FF8A80"; font.pixelSize: 10; font.bold: true; horizontalAlignment: Text.AlignHCenter; verticalAlignment: Text.AlignVCenter }
            onClicked: routeMap.clearTrack()
        }
    }

    // Bottom native VESC Tool telemetry & action card
    Rectangle {
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.bottom: parent.bottom
        anchors.margins: 8
        height: bottomCol.implicitHeight + 16
        radius: 4
        color: vescPanel
        border.color: vescBorder
        border.width: 1
        z: 10

        ColumnLayout {
            id: bottomCol
            anchors.fill: parent
            anchors.margins: 8
            spacing: 8

            RowLayout {
                Layout.fillWidth: true
                spacing: 8

                Text {
                    text: routeMap.legendMin
                    color: vescTextDim
                    font.family: "monospace"
                    font.pixelSize: 11
                }

                Row {
                    spacing: 0
                    Rectangle { width: 22; height: 5; color: "#2196F3" }
                    Rectangle { width: 22; height: 5; color: "#4CAF50" }
                    Rectangle { width: 22; height: 5; color: "#FFC107" }
                    Rectangle { width: 22; height: 5; color: "#F44336" }
                }

                Text {
                    text: routeMap.legendMax + " " + routeMap.legendUnit
                    color: vescTextDim
                    font.family: "monospace"
                    font.pixelSize: 11
                }

                Text {
                    Layout.fillWidth: true
                    text: routeMap.statusMessage
                    color: vescTextMuted
                    font.pixelSize: 11
                    elide: Text.ElideRight
                    horizontalAlignment: Text.AlignRight
                }
            }

            RowLayout {
                Layout.fillWidth: true
                spacing: 8

                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 0
                    Text { text: "Дист."; color: vescTextMuted; font.pixelSize: 11 }
                    Text { text: routeMap.distanceKm.toFixed(2) + " km"; color: vescText; font.family: "monospace"; font.pixelSize: 13 }
                }
                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 0
                    Text { text: "Расход"; color: vescTextMuted; font.pixelSize: 11 }
                    Text { text: routeMap.avgWhPerKm.toFixed(1) + " Wh/km"; color: vescText; font.family: "monospace"; font.pixelSize: 13 }
                }
                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 0
                    Text { text: "Макс"; color: vescTextMuted; font.pixelSize: 11 }
                    Text { text: routeMap.maxSpeedKmh.toFixed(1) + " km/h"; color: vescText; font.family: "monospace"; font.pixelSize: 13 }
                }
                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 0
                    Text { text: "MOSFET"; color: vescTextMuted; font.pixelSize: 11 }
                    Text { text: routeMap.maxTempMos.toFixed(0) + " °C"; color: vescText; font.family: "monospace"; font.pixelSize: 13 }
                }
            }

            RowLayout {
                Layout.fillWidth: true
                spacing: 8

                Button {
                    Layout.fillWidth: true
                    Layout.preferredHeight: 38
                    text: routeMap.recording ? "Стоп запись" : "Запись"
                    background: Rectangle { radius: 4; color: routeMap.recording ? vescRed : vescAccent }
                    contentItem: Text { text: parent.text; color: "#FFFFFF"; font.pixelSize: 13; font.bold: true; horizontalAlignment: Text.AlignHCenter; verticalAlignment: Text.AlignVCenter }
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
                                VescIf.emitStatusMessage("Маршрут и CSV сохранены", true)
                            }
                        }
                    }
                }

                Button {
                    Layout.fillWidth: true
                    Layout.preferredHeight: 38
                    text: "Открыть CSV"
                    background: Rectangle { radius: 4; color: parent.down ? "#4A4A4A" : "#3A3A3A"; border.color: "#555555"; border.width: 1 }
                    contentItem: Text { text: parent.text; color: "#FFFFFF"; font.pixelSize: 13; horizontalAlignment: Text.AlignHCenter; verticalAlignment: Text.AlignVCenter }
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
