/*
    Copyright 2026 OpenMi-VESC

    This file is part of VESC Tool.

    VESC Tool is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    VESC Tool is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
    */

import QtQuick 2.7
import QtQuick.Controls 2.10
import QtQuick.Layouts 1.3

import Vedder.vesc.vescinterface 1.0
import Vedder.vesc.commands 1.0

Item {
    id: openMiItem
    property Commands mCommands: VescIf.commands()
    property string statusText: "Connect and tap Read"

    Timer {
        id: saveTimer
        property int step: 0
        interval: 110
        repeat: true
        onTriggered: {
            if (!VescIf.isPortConnected()) {
                stop()
                statusText = "Not connected"
                return
            }
            if (step === 0) {
                mCommands.sendTerminalCmd("mode 2 " + driveKmh.value + " " + driveCurr.value)
            } else if (step === 1) {
                mCommands.sendTerminalCmd("mode 3 " + sportKmh.value + " " + sportCurr.value)
            } else if (step === 2) {
                mCommands.sendTerminalCmd("kick " + kickKmh.value)
            } else if (step === 3) {
                mCommands.sendTerminalCmd("dpc " + dpcCurve.currentIndex)
            } else if (step === 4) {
                mCommands.sendTerminalCmd("cruise " + cruiseMode.currentIndex + " " + cruiseDelay.value + " " + (cruiseBeep.checked ? 1 : 0))
                stop()
            }
            step++
        }
    }

    Connections {
        target: mCommands
        function onPrintReceived(str) {
            var rx = /1\(ECO\)=(\d+)\s*kmh\s*(\d+)%.*2\(D\)=(\d+)\s*kmh\s*(\d+)%.*3\(S\)=(\d+)\s*kmh\s*(\d+)%/
            var m = str.match(rx)
            if (m) {
                ecoKmh.value = parseInt(m[1])
                ecoCurr.value = parseInt(m[2])
                driveKmh.value = parseInt(m[3])
                driveCurr.value = parseInt(m[4])
                sportKmh.value = parseInt(m[5])
                sportCurr.value = parseInt(m[6])
                var mk = str.match(/Kick=(\d+)\s*kmh/)
                if (mk) {
                    kickKmh.value = parseInt(mk[1])
                }
                var md = str.match(/DPC=(\d+)/)
                if (md) {
                    dpcCurve.currentIndex = Math.min(2, Math.max(0, parseInt(md[1])))
                }
                var mc = str.match(/Cruise=(\d+),\s*Delay=(\d+),\s*Beep=(\d+)/)
                if (mc) {
                    cruiseMode.currentIndex = Math.min(3, Math.max(0, parseInt(mc[1])))
                    cruiseDelay.value = Math.min(10, Math.max(1, parseInt(mc[2])))
                    cruiseBeep.checked = (parseInt(mc[3]) !== 0)
                }
                statusText = "Loaded from Scooter"
            } else if (str.indexOf("Saved Cruise:") !== -1 || str.indexOf("Saved Kick:") !== -1) {
                statusText = "Saved to Flash!"
            }
        }
    }

    ScrollView {
        anchors.fill: parent
        contentWidth: availableWidth
        clip: true

        ColumnLayout {
            width: parent.width
            spacing: 10

            GroupBox {
                title: "Ride Modes (ECO / DRIVE / SPORT)"
                Layout.fillWidth: true

                GridLayout {
                    anchors.fill: parent
                    columns: 3
                    rowSpacing: 8
                    columnSpacing: 6

                    Label { text: "Mode"; font.bold: true }
                    Label { text: "Speed (1337=unlim)"; font.bold: true; Layout.fillWidth: true }
                    Label { text: "Current %"; font.bold: true; Layout.fillWidth: true }

                    Label { text: "ECO" }
                    SpinBox { id: ecoKmh; from: 5; to: 1338; value: 15; editable: true; Layout.fillWidth: true }
                    SpinBox { id: ecoCurr; from: 5; to: 100; value: 50; editable: true; Layout.fillWidth: true }

                    Label { text: "DRIVE" }
                    SpinBox { id: driveKmh; from: 5; to: 1338; value: 25; editable: true; Layout.fillWidth: true }
                    SpinBox { id: driveCurr; from: 5; to: 100; value: 75; editable: true; Layout.fillWidth: true }

                    Label { text: "SPORT" }
                    SpinBox { id: sportKmh; from: 5; to: 1338; value: 1337; editable: true; Layout.fillWidth: true }
                    SpinBox { id: sportCurr; from: 5; to: 100; value: 100; editable: true; Layout.fillWidth: true }
                }
            }

            GroupBox {
                title: "Kickstart"
                Layout.fillWidth: true

                RowLayout {
                    anchors.fill: parent
                    spacing: 10
                    Label { text: "Min Speed (0 = Zero-Start)"; Layout.fillWidth: true }
                    SpinBox { id: kickKmh; from: 0; to: 15; value: 0; editable: true }
                }
            }

            GroupBox {
                title: "DPC Throttle Curve"
                Layout.fillWidth: true

                RowLayout {
                    anchors.fill: parent
                    spacing: 10
                    Label { text: "Curve"; Layout.fillWidth: true }
                    ComboBox {
                        id: dpcCurve
                        Layout.fillWidth: true
                        model: ["Flat (Linear)", "Quadratic (x^2)", "Cubic (x^3)"]
                    }
                }
            }

            GroupBox {
                title: "Cruise Control"
                Layout.fillWidth: true

                GridLayout {
                    anchors.fill: parent
                    columns: 2
                    rowSpacing: 8
                    columnSpacing: 8

                    Label { text: "Mode"; Layout.fillWidth: true }
                    ComboBox {
                        id: cruiseMode
                        Layout.fillWidth: true
                        model: ["Off", "Time (Hold)", "Single-Tap (Button)", "Double-Tap (Throttle)"]
                    }

                    Label { text: "Time Delay (s)"; Layout.fillWidth: true }
                    SpinBox {
                        id: cruiseDelay
                        from: 1; to: 10; value: 4; editable: true
                        enabled: cruiseMode.currentIndex === 1
                        Layout.fillWidth: true
                    }

                    CheckBox {
                        id: cruiseBeep
                        text: "Beep on Engage"
                        checked: true
                        Layout.columnSpan: 2
                    }
                }
            }

            RowLayout {
                Layout.fillWidth: true
                spacing: 8

                Button {
                    text: "Read"
                    Layout.fillWidth: true
                    onClicked: {
                        if (!VescIf.isPortConnected()) {
                            statusText = "Not connected"
                            return
                        }
                        statusText = "Reading..."
                        mCommands.sendTerminalCmd("mode")
                    }
                }

                Button {
                    text: "Save to Flash"
                    Layout.fillWidth: true
                    onClicked: {
                        if (!VescIf.isPortConnected()) {
                            statusText = "Not connected"
                            return
                        }
                        statusText = "Saving..."
                        mCommands.sendTerminalCmd("mode 1 " + ecoKmh.value + " " + ecoCurr.value)
                        saveTimer.step = 0
                        saveTimer.restart()
                    }
                }
            }

            Label {
                text: statusText
                Layout.fillWidth: true
                horizontalAlignment: Text.AlignHCenter
                opacity: 0.85
            }
        }
    }
}
