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

#ifndef PAGEAPPGENERAL_H
#define PAGEAPPGENERAL_H

#include <QWidget>
#include <QSpinBox>
#include <QLabel>
#include "vescinterface.h"
#include "widgets/paramtable.h"

namespace Ui {
class PageAppGeneral;
}

class PageAppGeneral : public QWidget
{
    Q_OBJECT

public:
    explicit PageAppGeneral(QWidget *parent = nullptr);
    ~PageAppGeneral();

    VescInterface *vesc() const;
    void setVesc(VescInterface *vesc);
    void reloadParams();

private slots:
    void on_servoSlider_valueChanged(int position);
    void on_servoCenterButton_clicked();
    void onReadModesClicked();
    void onSaveModesClicked();
    void onPrintReceived(QString str);

private:
    Ui::PageAppGeneral *ui;
    VescInterface *mVesc;
    QSpinBox *mEcoKmh = nullptr;
    QSpinBox *mEcoCurr = nullptr;
    QSpinBox *mDriveKmh = nullptr;
    QSpinBox *mDriveCurr = nullptr;
    QSpinBox *mSportKmh = nullptr;
    QSpinBox *mSportCurr = nullptr;
    QLabel *mModesStatus = nullptr;

};

#endif // PAGEAPPGENERAL_H
