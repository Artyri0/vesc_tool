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

#include "pageopenmi.h"
#include <QVBoxLayout>
#include <QGridLayout>
#include <QGroupBox>
#include <QRegularExpression>
#include <QTimer>

PageOpenMi::PageOpenMi(QWidget *parent) :
    QWidget(parent)
{
    auto *root = new QVBoxLayout(this);
    root->setContentsMargins(6, 6, 6, 6);
    root->setSpacing(8);

    auto makeSpin = [](QWidget *p, int minV, int maxV, int val, const QString &sfx) {
        auto *sb = new QSpinBox(p);
        sb->setRange(minV, maxV);
        sb->setValue(val);
        sb->setSuffix(sfx);
        sb->setMinimumHeight(26);
        return sb;
    };

    // Ride Modes Group
    auto *modesBox = new QGroupBox(tr("Ride Modes (ECO / DRIVE / SPORT)"), this);
    auto *modesGrid = new QGridLayout(modesBox);
    modesGrid->setSpacing(8);

    mEcoKmh    = makeSpin(modesBox, 5, 1338, 15, " km/h");
    mEcoCurr   = makeSpin(modesBox, 5, 100,  50, " %");
    mDriveKmh  = makeSpin(modesBox, 5, 1338, 25, " km/h");
    mDriveCurr = makeSpin(modesBox, 5, 100,  75, " %");
    mSportKmh  = makeSpin(modesBox, 5, 1338, 1337, " km/h");
    mSportCurr = makeSpin(modesBox, 5, 100,  100, " %");

    modesGrid->addWidget(new QLabel(tr("<b>Mode</b>"), modesBox), 0, 0);
    modesGrid->addWidget(new QLabel(tr("<b>Speed Limit (1337 = unlimited)</b>"), modesBox), 0, 1);
    modesGrid->addWidget(new QLabel(tr("<b>Current / Power Scale</b>"), modesBox), 0, 2);

    modesGrid->addWidget(new QLabel(tr("ECO"), modesBox), 1, 0);
    modesGrid->addWidget(mEcoKmh, 1, 1);
    modesGrid->addWidget(mEcoCurr, 1, 2);

    modesGrid->addWidget(new QLabel(tr("DRIVE"), modesBox), 2, 0);
    modesGrid->addWidget(mDriveKmh, 2, 1);
    modesGrid->addWidget(mDriveCurr, 2, 2);

    modesGrid->addWidget(new QLabel(tr("SPORT"), modesBox), 3, 0);
    modesGrid->addWidget(mSportKmh, 3, 1);
    modesGrid->addWidget(mSportCurr, 3, 2);

    modesGrid->setColumnStretch(1, 1);
    modesGrid->setColumnStretch(2, 1);
    root->addWidget(modesBox);

    // Kickstart Group
    auto *kickBox = new QGroupBox(tr("Kickstart"), this);
    auto *kickGrid = new QGridLayout(kickBox);
    kickGrid->setSpacing(8);

    mKickKmh = makeSpin(kickBox, 0, 15, 0, " km/h");
    kickGrid->addWidget(new QLabel(tr("Minimum Speed Threshold (0 = Zero-Start)"), kickBox), 0, 0);
    kickGrid->addWidget(mKickKmh, 0, 1);
    kickGrid->setColumnStretch(0, 1);
    kickGrid->setColumnStretch(1, 1);
    root->addWidget(kickBox);

    root->addStretch(1);
}

VescInterface *PageOpenMi::vesc() const
{
    return mVesc;
}

void PageOpenMi::setVesc(VescInterface *vesc)
{
    mVesc = vesc;
    if (mVesc) {
        connect(mVesc->commands(), &Commands::printReceived,
                this, &PageOpenMi::onPrintReceived, Qt::UniqueConnection);
    }
}

void PageOpenMi::readFromScooter()
{
    if (!mVesc || !mVesc->isPortConnected()) {
        return;
    }
    mVesc->commands()->sendTerminalCmd("mode");
}

void PageOpenMi::saveToFlash()
{
    if (!mVesc || !mVesc->isPortConnected()) {
        return;
    }
    const QString c1 = QString("mode 1 %1 %2").arg(mEcoKmh->value()).arg(mEcoCurr->value());
    const QString c2 = QString("mode 2 %1 %2").arg(mDriveKmh->value()).arg(mDriveCurr->value());
    const QString c3 = QString("mode 3 %1 %2").arg(mSportKmh->value()).arg(mSportCurr->value());
    const QString c4 = QString("kick %1").arg(mKickKmh->value());

    mVesc->commands()->sendTerminalCmd(c1);
    QTimer::singleShot(100, this, [this, c2]() {
        if (mVesc && mVesc->isPortConnected()) mVesc->commands()->sendTerminalCmd(c2);
    });
    QTimer::singleShot(200, this, [this, c3]() {
        if (mVesc && mVesc->isPortConnected()) mVesc->commands()->sendTerminalCmd(c3);
    });
    QTimer::singleShot(300, this, [this, c4]() {
        if (mVesc && mVesc->isPortConnected()) mVesc->commands()->sendTerminalCmd(c4);
    });
}

void PageOpenMi::onPrintReceived(QString str)
{
    static const QRegularExpression rxModes(
        "1\\(ECO\\)=(\\d+)\\s*kmh\\s*(\\d+)%.*2\\(D\\)=(\\d+)\\s*kmh\\s*(\\d+)%.*3\\(S\\)=(\\d+)\\s*kmh\\s*(\\d+)%");
    auto m = rxModes.match(str);
    if (m.hasMatch()) {
        mEcoKmh->setValue(m.captured(1).toInt());
        mEcoCurr->setValue(m.captured(2).toInt());
        mDriveKmh->setValue(m.captured(3).toInt());
        mDriveCurr->setValue(m.captured(4).toInt());
        mSportKmh->setValue(m.captured(5).toInt());
        mSportCurr->setValue(m.captured(6).toInt());

        static const QRegularExpression rxKick("Kick=(\\d+)\\s*kmh");
        auto mk = rxKick.match(str);
        if (mk.hasMatch()) {
            mKickKmh->setValue(mk.captured(1).toInt());
        }
        if (mVesc) mVesc->emitStatusMessage(tr("OpenMi: Loaded from Scooter"), true);
    } else if (str.contains("Saved Kick:")) {
        if (mVesc) mVesc->emitStatusMessage(tr("OpenMi: Saved to Flash!"), true);
    }
}
