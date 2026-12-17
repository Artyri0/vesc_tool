/*
    Copyright 2016 - 2017 Benjamin Vedder	benjamin@vedder.se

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

#include "pageappgeneral.h"
#include "ui_pageappgeneral.h"
#include <QGroupBox>
#include <QGridLayout>
#include <QPushButton>
#include <QRegularExpression>
#include <QTimer>

PageAppGeneral::PageAppGeneral(QWidget *parent) :
    QWidget(parent),
    ui(new Ui::PageAppGeneral)
{
    ui->setupUi(this);
    layout()->setContentsMargins(0, 0, 0, 0);
    mVesc = nullptr;

    auto *modesBox = new QGroupBox("OpenMi Scooter Modes (ECO / DRIVE / SPORT)", this);
    auto *grid = new QGridLayout(modesBox);
    auto makeSpin = [modesBox](int minV, int maxV, int val, const QString &sfx) {
        auto *sb = new QSpinBox(modesBox);
        sb->setRange(minV, maxV);
        sb->setValue(val);
        sb->setSuffix(sfx);
        return sb;
    };

    mEcoKmh   = makeSpin(5, 1338, 16, " km/h");
    mEcoCurr  = makeSpin(5, 100,  50, " %");
    mDriveKmh = makeSpin(5, 1338, 25, " km/h");
    mDriveCurr= makeSpin(5, 100,  75, " %");
    mSportKmh = makeSpin(5, 1338, 1337, " km/h");
    mSportCurr= makeSpin(5, 100,  100, " %");

    grid->addWidget(new QLabel("<b>Mode</b>", modesBox), 0, 0);
    grid->addWidget(new QLabel("<b>Speed Limit (1337 = unlimited)</b>", modesBox), 0, 1);
    grid->addWidget(new QLabel("<b>Current Scale</b>", modesBox), 0, 2);

    grid->addWidget(new QLabel("ECO", modesBox), 1, 0);
    grid->addWidget(mEcoKmh, 1, 1);
    grid->addWidget(mEcoCurr, 1, 2);

    grid->addWidget(new QLabel("DRIVE", modesBox), 2, 0);
    grid->addWidget(mDriveKmh, 2, 1);
    grid->addWidget(mDriveCurr, 2, 2);

    grid->addWidget(new QLabel("SPORT", modesBox), 3, 0);
    grid->addWidget(mSportKmh, 3, 1);
    grid->addWidget(mSportCurr, 3, 2);

    auto *readBtn = new QPushButton("Read Modes", modesBox);
    auto *saveBtn = new QPushButton("Save Modes to Flash", modesBox);
    mModesStatus = new QLabel("Connect and click Read Modes", modesBox);
    grid->addWidget(readBtn, 4, 0);
    grid->addWidget(saveBtn, 4, 1);
    grid->addWidget(mModesStatus, 4, 2);

    connect(readBtn, &QPushButton::clicked, this, &PageAppGeneral::onReadModesClicked);
    connect(saveBtn, &QPushButton::clicked, this, &PageAppGeneral::onSaveModesClicked);

    if (auto *vbox = qobject_cast<QVBoxLayout*>(layout())) {
        vbox->addWidget(modesBox);
    } else {
        layout()->addWidget(modesBox);
    }
}

PageAppGeneral::~PageAppGeneral()
{
    delete ui;
}

VescInterface *PageAppGeneral::vesc() const
{
    return mVesc;
}

void PageAppGeneral::setVesc(VescInterface *vesc)
{
    mVesc = vesc;

    if (mVesc) {
        connect(mVesc->commands(), &Commands::printReceived,
                this, &PageAppGeneral::onPrintReceived, Qt::UniqueConnection);
        reloadParams();
    }
}

void PageAppGeneral::reloadParams()
{
    if (mVesc) {
        ui->appTab->clearParams();
        ui->appTab->addParamSubgroup(mVesc->appConfig(), "general", "general");
    }
}

void PageAppGeneral::on_servoSlider_valueChanged(int position)
{
    if (mVesc) {
        mVesc->commands()->setServoPos(double(position) / 1000.0);
    }
}

void PageAppGeneral::on_servoCenterButton_clicked()
{
    ui->servoSlider->setValue(500);
}

void PageAppGeneral::onReadModesClicked()
{
    if (!mVesc || !mVesc->isPortConnected()) {
        mModesStatus->setText("Not connected");
        return;
    }
    mModesStatus->setText("Reading...");
    mVesc->commands()->sendTerminalCmd("mode");
}

void PageAppGeneral::onSaveModesClicked()
{
    if (!mVesc || !mVesc->isPortConnected()) {
        mModesStatus->setText("Not connected");
        return;
    }
    mModesStatus->setText("Saving...");
    const QString c1 = QString("mode 1 %1 %2").arg(mEcoKmh->value()).arg(mEcoCurr->value());
    const QString c2 = QString("mode 2 %1 %2").arg(mDriveKmh->value()).arg(mDriveCurr->value());
    const QString c3 = QString("mode 3 %1 %2").arg(mSportKmh->value()).arg(mSportCurr->value());
    mVesc->commands()->sendTerminalCmd(c1);
    QTimer::singleShot(100, this, [this, c2]() {
        if (mVesc && mVesc->isPortConnected()) mVesc->commands()->sendTerminalCmd(c2);
    });
    QTimer::singleShot(200, this, [this, c3]() {
        if (mVesc && mVesc->isPortConnected()) mVesc->commands()->sendTerminalCmd(c3);
    });
}

void PageAppGeneral::onPrintReceived(QString str)
{
    static const QRegularExpression rxAll(
        "1\\(ECO\\)=(\\d+)\\s*kmh\\s*(\\d+)%.*2\\(D\\)=(\\d+)\\s*kmh\\s*(\\d+)%.*3\\(S\\)=(\\d+)\\s*kmh\\s*(\\d+)%");
    auto m = rxAll.match(str);
    if (m.hasMatch()) {
        mEcoKmh->setValue(m.captured(1).toInt());
        mEcoCurr->setValue(m.captured(2).toInt());
        mDriveKmh->setValue(m.captured(3).toInt());
        mDriveCurr->setValue(m.captured(4).toInt());
        mSportKmh->setValue(m.captured(5).toInt());
        mSportCurr->setValue(m.captured(6).toInt());
        mModesStatus->setText("Loaded from ESC");
        return;
    }
    if (str.contains("Saved mode 3:")) {
        mModesStatus->setText("Saved to Flash!");
    }
}
