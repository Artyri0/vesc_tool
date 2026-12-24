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

#ifndef PAGEOPENMI_H
#define PAGEOPENMI_H

#include <QWidget>
#include <QSpinBox>
#include <QComboBox>
#include <QCheckBox>
#include <QLabel>
#include "vescinterface.h"

class PageOpenMi : public QWidget
{
    Q_OBJECT

public:
    explicit PageOpenMi(QWidget *parent = nullptr);
    VescInterface *vesc() const;
    void setVesc(VescInterface *vesc);
    void readFromScooter();
    void saveToFlash();

protected:
    void showEvent(QShowEvent *event) override;

private slots:
    void onPrintReceived(QString str);

private:
    VescInterface *mVesc = nullptr;
    QSpinBox *mEcoKmh = nullptr;
    QSpinBox *mEcoCurr = nullptr;
    QSpinBox *mDriveKmh = nullptr;
    QSpinBox *mDriveCurr = nullptr;
    QSpinBox *mSportKmh = nullptr;
    QSpinBox *mSportCurr = nullptr;
    QSpinBox *mKickKmh = nullptr;
    QComboBox *mCruiseMode = nullptr;
    QSpinBox *mCruiseDelay = nullptr;
    QCheckBox *mCruiseBeep = nullptr;
};

#endif // PAGEOPENMI_H
