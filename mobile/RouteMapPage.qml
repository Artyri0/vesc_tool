/*
    Copyright 2026 OpenMi-VESC

    This file is part of VESC Tool.

    VESC Tool is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.
*/

import QtQuick 2.12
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

        onPinchStarted: {
            prevScale = 1.0
        }

        onPinchUpdated: {
            if (pinch.scale > 0.01 && prevScale > 0.01) {
                var ratio = pinch.scale / prevScale
                var dz = Math.log(ratio) / Math.LN2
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

            onPressed: {
                lastX = mouse.x
                lastY = mouse.y
                dragging = true
            }
            onPositionChanged: {
                if (dragging) {
                    routeMap.panBy(mouse.x - lastX, mouse.y - lastY)
                    lastX = mouse.x
                    lastY = mouse.y
                }
            }
            onReleased: {
                dragging = false
            }
            onWheel: {
                var dz = wheel.angleDelta.y > 0 ? 0.6 : -0.6
                routeMap.zoomAt(dz, wheel.x, wheel.y)
            }
        }
    }

    // Top overlay: heatmap metric selector + legend
    ColumnLayout {
        anchors.top: parent.top
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.margins: 8
        spacing: 6
        z: 5

        Rectangle {
            Layout.fillWidth: true
            height: 40
            radius: 10
            color: "#CC181C22"
            border.color: "#44FFFFFF"
            border.width: 1

            RowLayout {
                anchors.fill: parent
                anchors.margins: 4
                spacing: 4

                Repeater {
                    model: ["km/h", "W", "A", "°C", "Wh/km"]
                    Rectangle {
                        Layout.fillWidth: true
                        Layout.fillHeight: true
                        radius: 7
                        color: routeMap.heatMode === index ? "#2a82da" : "#22FFFFFF"
                        Text {
                            anchors.centerIn: parent
                            text: modelData
                            color: "white"
                            font.pixelSize: 12
                            font.bold: routeMap.heatMode === index
                        }
                        MouseArea {
                            anchors.fill: parent
                            onClicked: routeMap.heatMode = index
                        }
                    }
                }

                Rectangle {
                    Layout.preferredWidth: 46
                    Layout.fillHeight: true
                    radius: 7
                    color: "#33FFFFFF"
                    Text {
                        anchors.centerIn: parent
                        text: routeMap.mapStyle === 0 ? "Dark" : "OSM"
                        color: "#E0E0E0"
                        font.pixelSize: 11
                        font.bold: true
                    }
                    MouseArea {
                        anchors.fill: parent
                        onClicked: routeMap.mapStyle = (routeMap.mapStyle === 0 ? 1 : 0)
                    }
                }
            }
        }

        // Colorbar legend + status
        Rectangle {
            Layout.fillWidth: true
            height: 26
            radius: 8
            color: "#BB181C22"

            RowLayout {
                anchors.fill: parent
                anchors.leftMargin: 8
                anchors.rightMargin: 8
                spacing: 6

                Text {
                    text: routeMap.legendMin
                    color: "#90CAF9"
                    font.pixelSize: 11
                    font.bold: true
                }

                Rectangle {
                    Layout.preferredWidth: 110
                    height: 8
                    radius: 4
                    gradient: Gradient {
                        orientation: Gradient.Horizontal
                        GradientStop { position: 0.00; color: "#2979FF" }
                        GradientStop { position: 0.25; color: "#00E5FF" }
                        GradientStop { position: 0.50; color: "#00E676" }
                        GradientStop { position: 0.75; color: "#FFD600" }
                        GradientStop { position: 1.00; color: "#FF3D00" }
                    }
                }

                Text {
                    text: routeMap.legendMax + " " + routeMap.legendUnit
                    color: "#FF8A65"
                    font.pixelSize: 11
                    font.bold: true
                }

                Text {
                    Layout.fillWidth: true
                    text: routeMap.statusMessage
                    color: "#B0BEC5"
                    font.pixelSize: 11
                    elide: Text.ElideRight
                    horizontalAlignment: Text.AlignRight
                }
            }
        }
    }

    // Right floating map controls
    ColumnLayout {
        anchors.right: parent.right
        anchors.verticalCenter: parent.verticalCenter
        anchors.rightMargin: 10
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
                width: 42
                height: 42
                radius: 21
                color: (modelData.act === "gps" && routeMap.followGps) ? "#DD2a82da" : "#CC181C22"
                border.color: "#55FFFFFF"
                border.width: 1
                Text {
                    anchors.centerIn: parent
                    text: modelData.lbl
                    color: "white"
                    font.pixelSize: 18
                    font.bold: true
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

    // Bottom floating stats & action panel
    Rectangle {
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.bottom: parent.bottom
        anchors.margins: 8
        height: bottomCol.implicitHeight + 16
        radius: 12
        color: "#DD181C22"
        border.color: "#44FFFFFF"
        border.width: 1
        z: 5

        ColumnLayout {
            id: bottomCol
            anchors.fill: parent
            anchors.margins: 8
            spacing: 8

            RowLayout {
                Layout.fillWidth: true
                spacing: 4

                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 0
                    Text { text: "DIST"; color: "#90A4AE"; font.pixelSize: 10; Layout.alignment: Qt.AlignHCenter }
                    Text { text: routeMap.distanceKm.toFixed(2) + " km"; color: "white"; font.pixelSize: 13; font.bold: true; Layout.alignment: Qt.AlignHCenter }
                }
                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 0
                    Text { text: "AVG"; color: "#90A4AE"; font.pixelSize: 10; Layout.alignment: Qt.AlignHCenter }
                    Text { text: routeMap.avgWhPerKm.toFixed(1) + " Wh/km"; color: "#00E676"; font.pixelSize: 13; font.bold: true; Layout.alignment: Qt.AlignHCenter }
                }
                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 0
                    Text { text: "MAX"; color: "#90A4AE"; font.pixelSize: 10; Layout.alignment: Qt.AlignHCenter }
                    Text { text: routeMap.maxSpeedKmh.toFixed(1) + " km/h"; color: "#FFD600"; font.pixelSize: 13; font.bold: true; Layout.alignment: Qt.AlignHCenter }
                }
                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 0
                    Text { text: "TMOS"; color: "#90A4AE"; font.pixelSize: 10; Layout.alignment: Qt.AlignHCenter }
                    Text { text: routeMap.maxTempMos.toFixed(0) + " °C"; color: "#FF8A65"; font.pixelSize: 13; font.bold: true; Layout.alignment: Qt.AlignHCenter }
                }
            }

            RowLayout {
                Layout.fillWidth: true
                spacing: 8

                Button {
                    Layout.fillWidth: true
                    text: routeMap.recording ? "Stop Rec" : "Record Route"
                    highlighted: routeMap.recording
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
                                VescIf.emitStatusMessage("Route & CSV Saved", true)
                            }
                        }
                    }
                }

                Button {
                    Layout.fillWidth: true
                    text: "Open CSV"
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
