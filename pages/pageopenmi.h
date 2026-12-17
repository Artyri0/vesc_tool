/*
    Copyright 2026 OpenMi-VESC

    This file is part of VESC Tool.
    */

#ifndef PAGEOPENMI_H
#define PAGEOPENMI_H

#include <QWidget>
#include <QSpinBox>
#include <QLabel>
#include "vescinterface.h"

class PageOpenMi : public QWidget
{
    Q_OBJECT

public:
    explicit PageOpenMi(QWidget *parent = nullptr);
    VescInterface *vesc() const;
    void setVesc(VescInterface *vesc);

private slots:
    void onReadClicked();
    void onSaveClicked();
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
    QLabel *mStatusLabel = nullptr;
};

#endif // PAGEOPENMI_H
