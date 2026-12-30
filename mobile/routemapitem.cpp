/*
    Copyright 2026 OpenMi-VESC

    This file is part of VESC Tool.

    VESC Tool is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.
*/

#include "routemapitem.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QNetworkRequest>
#include <QStandardPaths>
#include <QTextStream>
#include <QUrl>
#include <algorithm>
#include <cmath>

#ifdef Q_OS_ANDROID
#include <QtAndroid>
#include <QAndroidJniObject>
#endif

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

static inline double clampDouble(double v, double lo, double hi) {
    return (v < lo) ? lo : ((v > hi) ? hi : v);
}

static inline double normalizeAngle(double deg) {
    deg = std::fmod(deg, 360.0);
    if (deg < 0.0) deg += 360.0;
    return deg;
}

RouteMapItem::RouteMapItem(QQuickItem *parent)
    : QQuickPaintedItem(parent)
{
    setAntialiasing(true);
    setOpaquePainting(true);

    mCacheDir = QStandardPaths::writableLocation(QStandardPaths::CacheLocation) + "/openmi_map_tiles_v4";
    QDir().mkpath(mCacheDir);

    connect(&mNet, &QNetworkAccessManager::finished, this, &RouteMapItem::onTileReply);
    connect(&mGpsPollTimer, &QTimer::timeout, this, &RouteMapItem::onGpsPollTick);
    mGpsPollTimer.setInterval(250);
}

RouteMapItem::~RouteMapItem()
{
    mGpsPollTimer.stop();
#ifdef Q_OS_ANDROID
    QAndroidJniObject::callStaticMethod<void>(
        "com/vedder/vesc/Utils", "stopNativeGps",
        "(Landroid/content/Context;)V",
        QtAndroid::androidActivity().object());
#endif
#ifdef HAS_POS
    if (mPosSource) {
        mPosSource->stopUpdates();
    }
#endif
}

double RouteMapItem::lonToTileX(double lon, double zoom)
{
    return (lon + 180.0) / 360.0 * std::pow(2.0, zoom);
}

double RouteMapItem::latToTileY(double lat, double zoom)
{
    double clat = clampDouble(lat, -85.0511, 85.0511);
    double rad = clat * M_PI / 180.0;
    return (1.0 - std::asinh(std::tan(rad)) / M_PI) * 0.5 * std::pow(2.0, zoom);
}

double RouteMapItem::tileXToLon(double tx, double zoom)
{
    return tx / std::pow(2.0, zoom) * 360.0 - 180.0;
}

double RouteMapItem::tileYToLat(double ty, double zoom)
{
    double n = M_PI - 2.0 * M_PI * ty / std::pow(2.0, zoom);
    return 180.0 / M_PI * std::atan(std::sinh(n));
}

double RouteMapItem::haversineMeters(double lat1, double lon1, double lat2, double lon2)
{
    const double R = 6371000.0;
    double dLat = (lat2 - lat1) * M_PI / 180.0;
    double dLon = (lon2 - lon1) * M_PI / 180.0;
    double a = std::sin(dLat * 0.5) * std::sin(dLat * 0.5) +
               std::cos(lat1 * M_PI / 180.0) * std::cos(lat2 * M_PI / 180.0) *
               std::sin(dLon * 0.5) * std::sin(dLon * 0.5);
    return 2.0 * R * std::atan2(std::sqrt(a), std::sqrt(std::max(0.0, 1.0 - a)));
}

double RouteMapItem::bearingBetween(double lat1, double lon1, double lat2, double lon2)
{
    double phi1 = lat1 * M_PI / 180.0;
    double phi2 = lat2 * M_PI / 180.0;
    double dLam = (lon2 - lon1) * M_PI / 180.0;
    double y = std::sin(dLam) * std::cos(phi2);
    double x = std::cos(phi1) * std::sin(phi2) - std::sin(phi1) * std::cos(phi2) * std::cos(dLam);
    return normalizeAngle(std::atan2(y, x) * 180.0 / M_PI);
}

QColor RouteMapItem::heatColor(double t)
{
    t = clampDouble(t, 0.0, 1.0);
    struct Stop { double p; int r; int g; int b; };
    static const Stop stops[4] = {
        { 0.00,  33, 150, 243 }, // #2196F3 Blue (slow)
        { 0.38,  76, 175,  80 }, // #4CAF50 Green (normal)
        { 0.72, 255, 193,   7 }, // #FFC107 Yellow (fast)
        { 1.00, 244,  67,  54 }  // #F44336 Red (peak)
    };

    for (int i = 0; i < 3; ++i) {
        if (t <= stops[i + 1].p) {
            double f = (t - stops[i].p) / (stops[i + 1].p - stops[i].p);
            int r = int(stops[i].r + f * (stops[i + 1].r - stops[i].r));
            int g = int(stops[i].g + f * (stops[i + 1].g - stops[i].g));
            int b = int(stops[i].b + f * (stops[i + 1].b - stops[i].b));
            return QColor(r, g, b);
        }
    }
    return QColor(244, 67, 54);
}

double RouteMapItem::metricNorm(const RouteTrackPoint &pt) const
{
    switch (mHeatMode) {
    case 0: return clampDouble(pt.speedKmh / 32.0, 0.0, 1.0);
    case 1: return clampDouble(pt.powerW / 1100.0, 0.0, 1.0);
    case 2: return clampDouble(pt.currentIn / 30.0, 0.0, 1.0);
    case 3: return clampDouble((pt.tempMos - 20.0) / 45.0, 0.0, 1.0);
    case 4: return clampDouble((pt.whPerKm - 5.0) / 35.0, 0.0, 1.0);
    default: return 0.0;
    }
}

QString RouteMapItem::legendMin() const
{
    switch (mHeatMode) {
    case 0: return QStringLiteral("0");
    case 1: return QStringLiteral("0");
    case 2: return QStringLiteral("0");
    case 3: return QStringLiteral("20");
    case 4: return QStringLiteral("5");
    default: return QStringLiteral("0");
    }
}

QString RouteMapItem::legendMax() const
{
    switch (mHeatMode) {
    case 0: return QStringLiteral("32+");
    case 1: return QStringLiteral("1100+");
    case 2: return QStringLiteral("30+");
    case 3: return QStringLiteral("65+");
    case 4: return QStringLiteral("40+");
    default: return QStringLiteral("32+");
    }
}

QString RouteMapItem::legendUnit() const
{
    switch (mHeatMode) {
    case 0: return QStringLiteral("km/h");
    case 1: return QStringLiteral("W");
    case 2: return QStringLiteral("A");
    case 3: return QStringLiteral("°C");
    case 4: return QStringLiteral("Wh/km");
    default: return QStringLiteral("km/h");
    }
}

void RouteMapItem::setHeatMode(int mode)
{
    mode = std::max(0, std::min(4, mode));
    if (mHeatMode != mode) {
        mHeatMode = mode;
        emit heatModeChanged();
        update();
    }
}

void RouteMapItem::setMapStyle(int style)
{
    style = std::max(0, std::min(2, style));
    if (mMapStyle != style) {
        mMapStyle = style;
        emit mapStyleChanged();
        update();
    }
}

void RouteMapItem::setFollowGps(bool follow)
{
    if (mFollowGps != follow) {
        mFollowGps = follow;
        emit followGpsChanged();
        if (mFollowGps && mHasGpsFix) {
            mCenterLat = mGpsLat;
            mCenterLon = mGpsLon;
            update();
        }
    }
}

void RouteMapItem::setAutoRotate(bool enabled)
{
    if (mAutoRotate != enabled) {
        mAutoRotate = enabled;
        if (!mAutoRotate) {
            mBearingDeg = 0.0;
        } else if (mHasHeading) {
            mBearingDeg = mGpsHeadingDeg;
        }
        emit bearingChanged();
        update();
    }
}

void RouteMapItem::rotateBy(double deltaDeg)
{
    if (std::abs(deltaDeg) < 0.05) return;
    if (mAutoRotate) {
        mAutoRotate = false;
    }
    mBearingDeg = normalizeAngle(mBearingDeg - deltaDeg);
    emit bearingChanged();
    update();
}

void RouteMapItem::resetNorth()
{
    if (std::abs(mBearingDeg) > 1.0 && !mAutoRotate) {
        mBearingDeg = 0.0;
        emit bearingChanged();
        update();
    } else {
        setAutoRotate(!mAutoRotate);
        setStatus(mAutoRotate ? QStringLiteral("Поворот по курсу") : QStringLiteral("Север вверх"));
    }
}

void RouteMapItem::setRecording(bool rec)
{
    if (mRecording != rec) {
        mRecording = rec;
        if (mRecording) {
            mLiveBaseWh = -1.0;
            startGps(true);
            setFollowGps(true);
            // Add current position as immediate starting point if we have a fix
            if (mHasGpsFix && mPoints.isEmpty()) {
                RouteTrackPoint pt;
                pt.lat = mGpsLat;
                pt.lon = mGpsLon;
                pt.gpsSpeedKmh = mGpsSpeedKmh;
                pt.speedKmh = mHasLiveTelemetry ? mLastSampleSpeed : mGpsSpeedKmh;
                pt.vIn = mHasLiveTelemetry ? mLastSampleVIn : 0.0;
                pt.currentIn = mHasLiveTelemetry ? mLastSampleIIn : 0.0;
                pt.powerW = std::max(0.0, pt.vIn * pt.currentIn);
                pt.tempMos = mHasLiveTelemetry ? mLastSampleTMos : 0.0;
                mPoints.append(pt);
                recomputeStats();
            }
            setStatus(QStringLiteral("Запись маршрута..."));
        } else {
            setStatus(QStringLiteral("Записано %1 точек").arg(mPoints.size()));
        }
        emit recordingChanged();
        update();
    }
}

void RouteMapItem::setStatus(const QString &msg)
{
    if (mStatusMessage != msg) {
        mStatusMessage = msg;
        emit statusMessageChanged();
    }
}

void RouteMapItem::processFix(double lat, double lon, double speedMs, bool hasSpeed,
                              double bearingDeg, bool hasBearing, double accM, bool isGps)
{
    if (std::abs(lat) < 0.0001 && std::abs(lon) < 0.0001) {
        return;
    }

    qint64 nowMs = QDateTime::currentMSecsSinceEpoch();

    // If we recently had satellite GPS (<= 25 m), ignore coarse network fixes (> 40 m)
    if (isGps && accM <= 25.0) {
        mLastHighAccMs = nowMs;
    } else if (!isGps && mLastHighAccMs > 0 && (nowMs - mLastHighAccMs) < 12000 && accM > 40.0) {
        return;
    }

    double movedM = mHasGpsFix ? haversineMeters(mGpsLat, mGpsLon, lat, lon) : 0.0;
    double rawSpdKmh = -1.0;

    // 1. Prefer true satellite Doppler speed from Android Location.getSpeed()
    if (hasSpeed && accM <= 45.0 && !std::isnan(speedMs) && speedMs >= 0.0 && speedMs <= 28.0) {
        rawSpdKmh = speedMs * 3.6;
    } else if (isGps && accM <= 25.0 && mHasGpsFix && mLastGpsMs > 0) {
        // 2. Safe displacement fallback ONLY for crisp GPS fixes (never network jumps!)
        double dtSec = (nowMs - mLastGpsMs) / 1000.0;
        if (dtSec >= 0.4 && dtSec <= 4.0 && movedM < 45.0) {
            rawSpdKmh = (movedM >= 1.5) ? ((movedM / dtSec) * 3.6) : 0.0;
        }
    }

    if (rawSpdKmh >= 0.0) {
        rawSpdKmh = clampDouble(rawSpdKmh, 0.0, 90.0);
        if (rawSpdKmh < 0.8) {
            mGpsSpeedKmh = 0.0;
        } else if (!mHasGpsFix || mGpsSpeedKmh < 0.5) {
            mGpsSpeedKmh = rawSpdKmh;
        } else {
            mGpsSpeedKmh = 0.65 * rawSpdKmh + 0.35 * mGpsSpeedKmh;
        }
    } else if (!isGps && accM > 45.0) {
        mGpsSpeedKmh = 0.0;
    }

    // Heading
    if (hasBearing && mGpsSpeedKmh > 2.5 && !std::isnan(bearingDeg)) {
        mGpsHeadingDeg = normalizeAngle(bearingDeg);
        mHasHeading = true;
    } else if (mHasGpsFix && isGps && accM <= 30.0 && movedM >= 3.0 && movedM < 100.0) {
        mGpsHeadingDeg = bearingBetween(mGpsLat, mGpsLon, lat, lon);
        mHasHeading = true;
    }

    bool firstFix = !mHasGpsFix;
    mHasGpsFix = true;
    mGpsLat = lat;
    mGpsLon = lon;
    mGpsAccM = accM;
    mGpsIsSat = isGps;
    mLastGpsMs = nowMs;
    emit gpsChanged();

    if (firstFix || mFollowGps) {
        mCenterLat = lat;
        mCenterLon = lon;
        if (firstFix && mZoom < 16.5) {
            mZoom = 17.0;
        }
    }
    if (mAutoRotate && mHasHeading) {
        mBearingDeg = mGpsHeadingDeg;
        emit bearingChanged();
    }

    // TripRecordingManager.kt proven rules:
    // - discard coarse fixes (> 45 m) from route polyline
    // - anti-spiderweb: skip recording while stationary (ESC < 1.0 km/h & GPS < 1.5 km/h)
    // - step >= 3.0 m, reject jumps > 100.0 m
    if (mRecording && accM <= 45.0) {
        bool stationary = mHasLiveTelemetry && (mLastSampleSpeed < 1.0) && (mGpsSpeedKmh < 1.5);
        if (!stationary || mPoints.isEmpty()) {
            bool accept = mPoints.isEmpty();
            double segDist = 0.0;
            if (!accept) {
                segDist = haversineMeters(mPoints.last().lat, mPoints.last().lon, lat, lon);
                accept = (segDist >= 3.0 && segDist <= 100.0);
            }
            if (accept) {
                RouteTrackPoint pt;
                pt.lat = lat;
                pt.lon = lon;
                pt.gpsSpeedKmh = mGpsSpeedKmh;
                pt.speedKmh = (mHasLiveTelemetry && mLastSampleSpeed > 0.5) ? mLastSampleSpeed : mGpsSpeedKmh;
                pt.vIn = mHasLiveTelemetry ? mLastSampleVIn : 0.0;
                pt.currentIn = mHasLiveTelemetry ? mLastSampleIIn : 0.0;
                pt.powerW = std::max(0.0, pt.vIn * pt.currentIn);
                pt.tempMos = mHasLiveTelemetry ? mLastSampleTMos : 0.0;
                if (mHasLiveTelemetry) {
                    if (mLiveBaseWh < 0.0) mLiveBaseWh = mLastSampleWh;
                    pt.whUsed = std::max(0.0, mLastSampleWh - mLiveBaseWh);
                }
                pt.distM = mPoints.isEmpty() ? 0.0 : (mPoints.last().distM + segDist);

                pt.whPerKm = 0.0;
                for (int k = mPoints.size() - 1; k >= 0; --k) {
                    double dM = pt.distM - mPoints[k].distM;
                    if (dM >= 40.0) {
                        double dWh = pt.whUsed - mPoints[k].whUsed;
                        pt.whPerKm = clampDouble(dWh / (dM / 1000.0), 0.0, 60.0);
                        break;
                    }
                }

                mPoints.append(pt);
                recomputeStats();
                setStatus(QStringLiteral("Запись · %1 тчк (±%2 м)").arg(mPoints.size()).arg(int(std::round(mGpsAccM))));
            }
        }
    } else if (!mRecording && mPoints.isEmpty()) {
        setStatus(QStringLiteral("%1 ±%2 м").arg(isGps ? QStringLiteral("GPS") : QStringLiteral("Сеть")).arg(int(std::round(mGpsAccM))));
    }

    update();
}

void RouteMapItem::onGpsPollTick()
{
    // Auto-zero GPS speed if no fresh fix for > 4 seconds (prevents frozen speed!)
    if (mHasGpsFix && mGpsSpeedKmh > 0.0 && mLastGpsMs > 0) {
        if ((QDateTime::currentMSecsSinceEpoch() - mLastGpsMs) > 4000) {
            mGpsSpeedKmh = 0.0;
            emit gpsChanged();
        }
    }

#ifdef Q_OS_ANDROID
    QAndroidJniObject jstr = QAndroidJniObject::callStaticObjectMethod(
        "com/vedder/vesc/Utils", "getNativeGpsData", "()Ljava/lang/String;");
    if (!jstr.isValid()) return;
    QString s = jstr.toString();
    if (s.isEmpty()) return;

    QStringList parts = s.split(';');
    if (parts.size() < 10) return;

    qint64 seq = parts[0].toLongLong();
    if (seq <= mLastNativeSeq) return;
    mLastNativeSeq = seq;

    double lat = parts[1].toDouble();
    double lon = parts[2].toDouble();
    double spd = parts[3].toDouble();
    bool hasSpd = (parts[4].toInt() != 0);
    double brg = parts[5].toDouble();
    bool hasBrg = (parts[6].toInt() != 0);
    double acc = parts[7].toDouble();
    bool isGps = (parts[8].toInt() != 0);

    processFix(lat, lon, spd, hasSpd, brg, hasBrg, acc, isGps);
#endif
}

void RouteMapItem::startGps(bool enable)
{
#ifdef Q_OS_ANDROID
    if (enable) {
        QAndroidJniObject::callStaticMethod<void>(
            "com/vedder/vesc/Utils", "startNativeGps",
            "(Landroid/content/Context;)V",
            QtAndroid::androidActivity().object());
        if (!mGpsPollTimer.isActive()) {
            mGpsPollTimer.start();
        }
        if (!mHasGpsFix) {
            setStatus(QStringLiteral("Поиск GPS..."));
        }
    } else if (!mRecording) {
        mGpsPollTimer.stop();
        QAndroidJniObject::callStaticMethod<void>(
            "com/vedder/vesc/Utils", "stopNativeGps",
            "(Landroid/content/Context;)V",
            QtAndroid::androidActivity().object());
    }
#elif defined(HAS_POS)
    if (enable) {
        if (!mPosSource) {
            mPosSource = QGeoPositionInfoSource::createDefaultSource(this);
            if (mPosSource) {
                mPosSource->setPreferredPositioningMethods(QGeoPositionInfoSource::AllPositioningMethods);
                connect(mPosSource, &QGeoPositionInfoSource::positionUpdated,
                        this, [this](const QGeoPositionInfo &info) {
                    if (!info.isValid() || !info.coordinate().isValid()) return;
                    bool hasSpd = info.hasAttribute(QGeoPositionInfo::GroundSpeed);
                    double spd = hasSpd ? info.attribute(QGeoPositionInfo::GroundSpeed) : 0.0;
                    bool hasBrg = info.hasAttribute(QGeoPositionInfo::Direction);
                    double brg = hasBrg ? info.attribute(QGeoPositionInfo::Direction) : 0.0;
                    double acc = info.hasAttribute(QGeoPositionInfo::HorizontalAccuracy)
                                     ? info.attribute(QGeoPositionInfo::HorizontalAccuracy) : 25.0;
                    processFix(info.coordinate().latitude(), info.coordinate().longitude(),
                               spd, hasSpd, brg, hasBrg, acc, acc <= 30.0);
                });
                mPosSource->setUpdateInterval(500);
                mPosSource->startUpdates();
            }
        } else {
            mPosSource->startUpdates();
        }
        if (!mGpsPollTimer.isActive()) mGpsPollTimer.start();
    } else if (!mRecording) {
        mGpsPollTimer.stop();
        if (mPosSource) mPosSource->stopUpdates();
    }
#else
    Q_UNUSED(enable)
    setStatus(QStringLiteral("GPS отключён"));
#endif
}

void RouteMapItem::addLiveTelemetry(double speedKmh, double vIn, double currentIn,
                                    double tempMos, double whUsed, double tachoMeters)
{
    mLastSampleSpeed = std::abs(speedKmh);
    mLastSampleVIn = vIn;
    mLastSampleIIn = currentIn;
    mLastSampleTMos = tempMos;
    mLastSampleWh = whUsed;
    mLastSampleTacho = tachoMeters;
    mHasLiveTelemetry = true;
    emit telemetryChanged();
}

void RouteMapItem::clearTrack()
{
    mPoints.clear();
    mLiveBaseWh = -1.0;
    recomputeStats();
    setStatus(QStringLiteral("Карта очищена"));
    update();
}

void RouteMapItem::centerOnGps()
{
    if (mHasGpsFix) {
        mCenterLat = mGpsLat;
        mCenterLon = mGpsLon;
        if (mZoom < 16.5) {
            mZoom = 17.0;
        }
        setFollowGps(true);
        setStatus(QStringLiteral("Слежение за GPS"));
        update();
    } else {
        startGps(true);
        setStatus(QStringLiteral("Поиск GPS..."));
    }
}

void RouteMapItem::fitTrack()
{
    if (mPoints.isEmpty()) {
        setStatus(QStringLiteral("Нет маршрута"));
        return;
    }

    double minLat = mPoints.first().lat, maxLat = minLat;
    double minLon = mPoints.first().lon, maxLon = minLon;
    for (int i = 1; i < mPoints.size(); ++i) {
        minLat = std::min(minLat, mPoints[i].lat);
        maxLat = std::max(maxLat, mPoints[i].lat);
        minLon = std::min(minLon, mPoints[i].lon);
        maxLon = std::max(maxLon, mPoints[i].lon);
    }

    mCenterLat = 0.5 * (minLat + maxLat);
    mCenterLon = 0.5 * (minLon + maxLon);
    setFollowGps(false);
    mBearingDeg = 0.0;
    mAutoRotate = false;
    emit bearingChanged();

    double w = std::max(100.0, width() * 0.8);
    double h = std::max(100.0, height() * 0.6);

    double bestZoom = 17.0;
    for (double z = 18.0; z >= 4.0; z -= 0.25) {
        double dx = std::abs(lonToTileX(maxLon, z) - lonToTileX(minLon, z)) * 256.0;
        double dy = std::abs(latToTileY(minLat, z) - latToTileY(maxLat, z)) * 256.0;
        if (dx <= w && dy <= h) {
            bestZoom = z;
            break;
        }
    }
    mZoom = clampDouble(bestZoom, 4.0, 18.0);
    setStatus(QStringLiteral("Маршрут в экране"));
    update();
}

void RouteMapItem::panBy(double dx, double dy)
{
    if (mFollowGps) {
        setFollowGps(false);
    }
    // Rotate screen drag vector into map north-up coordinates
    double rad = mBearingDeg * M_PI / 180.0;
    double rx = dx * std::cos(rad) - dy * std::sin(rad);
    double ry = dx * std::sin(rad) + dy * std::cos(rad);

    double cx = lonToTileX(mCenterLon, mZoom) - rx / 256.0;
    double cy = latToTileY(mCenterLat, mZoom) - ry / 256.0;
    mCenterLon = clampDouble(tileXToLon(cx, mZoom), -180.0, 180.0);
    mCenterLat = clampDouble(tileYToLat(cy, mZoom), -85.0, 85.0);
    update();
}

void RouteMapItem::zoomAt(double deltaZoom, double sx, double sy)
{
    double newZoom = clampDouble(mZoom + deltaZoom, 3.0, 19.0);
    if (std::abs(newZoom - mZoom) < 1e-4) {
        return;
    }

    double vx = sx - width() * 0.5;
    double vy = sy - height() * 0.5;
    double rad = mBearingDeg * M_PI / 180.0;
    double mx = vx * std::cos(rad) - vy * std::sin(rad);
    double my = vx * std::sin(rad) + vy * std::cos(rad);

    double oldCx = lonToTileX(mCenterLon, mZoom);
    double oldCy = latToTileY(mCenterLat, mZoom);
    double anchorLon = tileXToLon(oldCx + mx / 256.0, mZoom);
    double anchorLat = tileYToLat(oldCy + my / 256.0, mZoom);

    mZoom = newZoom;
    double newAnchorX = lonToTileX(anchorLon, mZoom);
    double newAnchorY = latToTileY(anchorLat, mZoom);
    double newCx = newAnchorX - mx / 256.0;
    double newCy = newAnchorY - my / 256.0;

    mCenterLon = clampDouble(tileXToLon(newCx, mZoom), -180.0, 180.0);
    mCenterLat = clampDouble(tileYToLat(newCy, mZoom), -85.0, 85.0);
    update();
}

bool RouteMapItem::loadCsvFile(QString filePath)
{
    if (filePath.startsWith(QStringLiteral("file://"))) {
        filePath = QUrl(filePath).toLocalFile();
    }

    QFile file(filePath);
    if (!file.open(QIODevice::ReadOnly | QIODevice::Text)) {
        setStatus(QStringLiteral("Не удалось открыть CSV"));
        return false;
    }

    QTextStream in(&file);
    if (in.atEnd()) {
        setStatus(QStringLiteral("Пустой CSV"));
        return false;
    }

    QString headerLine = in.readLine().trimmed();
    QChar sep = headerLine.contains(';') ? ';' : ',';
    QStringList headers = headerLine.split(sep);

    auto colIdx = [&](const QString &name) -> int {
        for (int i = 0; i < headers.size(); ++i) {
            if (headers[i].trimmed() == name) {
                return i;
            }
        }
        return -1;
    };

    int iLat = colIdx(QStringLiteral("gnss_lat"));
    int iLon = colIdx(QStringLiteral("gnss_lon"));
    if (iLat < 0 || iLon < 0) {
        setStatus(QStringLiteral("В CSV нет GPS"));
        return false;
    }

    int iVin = colIdx(QStringLiteral("input_voltage"));
    int iTMos = colIdx(QStringLiteral("temp_mos_max"));
    int iIIn = colIdx(QStringLiteral("current_in"));
    int iWh = colIdx(QStringLiteral("watt_hours_used"));
    int iSpd = colIdx(QStringLiteral("speed_meters_per_sec"));
    int iGVel = colIdx(QStringLiteral("gnss_gVel"));

    QVector<RouteTrackPoint> loaded;
    loaded.reserve(2048);

    double baseWh = -1.0;
    double cumDist = 0.0;
    bool hasLast = false;
    double lastLat = 0.0, lastLon = 0.0;

    while (!in.atEnd()) {
        QString line = in.readLine().trimmed();
        if (line.isEmpty()) continue;
        QStringList cols = line.split(sep);
        if (cols.size() <= std::max(iLat, iLon)) continue;

        bool okLat = false, okLon = false;
        double lat = cols[iLat].toDouble(&okLat);
        double lon = cols[iLon].toDouble(&okLon);
        if (!okLat || !okLon || (std::abs(lat) < 0.0001 && std::abs(lon) < 0.0001)) {
            continue;
        }

        double segDist = 0.0;
        if (hasLast) {
            segDist = haversineMeters(lastLat, lastLon, lat, lon);
            if (segDist < 1.2) {
                continue;
            }
            if (segDist < 500.0) {
                cumDist += segDist;
            }
        }
        hasLast = true;
        lastLat = lat;
        lastLon = lon;

        auto valAt = [&](int idx) -> double {
            return (idx >= 0 && idx < cols.size()) ? cols[idx].toDouble() : 0.0;
        };

        RouteTrackPoint pt;
        pt.lat = lat;
        pt.lon = lon;
        pt.vIn = valAt(iVin);
        pt.currentIn = valAt(iIIn);
        pt.powerW = std::max(0.0, pt.vIn * pt.currentIn);
        pt.tempMos = valAt(iTMos);

        double gSpd = (iGVel >= 0) ? (std::abs(valAt(iGVel)) * 3.6) : 0.0;
        double eSpd = std::abs(valAt(iSpd)) * 3.6;
        pt.gpsSpeedKmh = gSpd;
        pt.speedKmh = (eSpd > 0.5) ? eSpd : gSpd;

        double wh = valAt(iWh);
        if (baseWh < 0.0) baseWh = wh;
        pt.whUsed = std::max(0.0, wh - baseWh);
        pt.distM = cumDist;

        pt.whPerKm = 0.0;
        for (int k = loaded.size() - 1; k >= 0; --k) {
            double dM = pt.distM - loaded[k].distM;
            if (dM >= 40.0) {
                double dWh = pt.whUsed - loaded[k].whUsed;
                pt.whPerKm = clampDouble(dWh / (dM / 1000.0), 0.0, 60.0);
                break;
            }
        }

        loaded.append(pt);
    }

    if (loaded.isEmpty()) {
        setStatus(QStringLiteral("Нет GPS-точек в CSV"));
        return false;
    }

    mPoints = loaded;
    recomputeStats();
    fitTrack();
    setStatus(QStringLiteral("%1 · %2 тчк").arg(QFileInfo(filePath).fileName()).arg(mPoints.size()));
    return true;
}

void RouteMapItem::recomputeStats()
{
    mDistanceKm = 0.0;
    mEnergyWh = 0.0;
    mAvgWhPerKm = 0.0;
    mMaxSpeedKmh = 0.0;
    mMaxPowerW = 0.0;
    mMaxTempMos = 0.0;
    mMinVoltage = 0.0;

    if (!mPoints.isEmpty()) {
        mDistanceKm = mPoints.last().distM / 1000.0;
        mEnergyWh = mPoints.last().whUsed;
        if (mDistanceKm > 0.02 && mEnergyWh > 0.01) {
            mAvgWhPerKm = mEnergyWh / mDistanceKm;
        }
        double minV = 999.0;
        for (int i = 0; i < mPoints.size(); ++i) {
            const RouteTrackPoint &p = mPoints[i];
            mMaxSpeedKmh = std::max(mMaxSpeedKmh, p.speedKmh);
            mMaxPowerW = std::max(mMaxPowerW, p.powerW);
            mMaxTempMos = std::max(mMaxTempMos, p.tempMos);
            if (p.vIn > 5.0) {
                minV = std::min(minV, p.vIn);
            }
        }
        mMinVoltage = (minV < 900.0) ? minV : 0.0;
    }

    emit trackStatsChanged();
}

QString RouteMapItem::tileKey(int style, int z, int x, int y) const
{
    return QStringLiteral("%1_%2_%3_%4").arg(style).arg(z).arg(x).arg(y);
}

QString RouteMapItem::tileCachePath(int style, int z, int x, int y) const
{
    return QStringLiteral("%1/%2_%3_%4_%5.png").arg(mCacheDir).arg(style).arg(z).arg(x).arg(y);
}

void RouteMapItem::requestTile(int style, int z, int x, int y)
{
    QString key = tileKey(style, z, x, y);
    if (mTileCache.contains(key) || mTilePending.contains(key)) {
        return;
    }

    qint64 nowMs = QDateTime::currentMSecsSinceEpoch();
    if (mTileRetryAfter.contains(key) && nowMs < mTileRetryAfter.value(key)) {
        return;
    }

    QString path = tileCachePath(style, z, x, y);
    if (QFile::exists(path)) {
        QPixmap pix;
        if (pix.load(path)) {
            mTileCache.insert(key, pix);
            mTileOrder.append(key);
            if (mTileOrder.size() > 180) {
                mTileCache.remove(mTileOrder.takeFirst());
            }
            return;
        }
    }

    if (mTilePending.size() >= 16) {
        return;
    }

    // style 0: Standard crisp OSM Mapnik (same as XiaomiScooterBase!)
    // style 1: Neutral Dark Charcoal OSM
    // style 2: Esri World Imagery Satellite
    QString urlStr;
    if (style == 2) {
        urlStr = QStringLiteral("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/%1/%2/%3")
                     .arg(z).arg(y).arg(x);
    } else {
        urlStr = QStringLiteral("https://tile.openstreetmap.org/%1/%2/%3.png")
                     .arg(z).arg(x).arg(y);
    }

    QUrl tileUrl(urlStr);
    QNetworkRequest req(tileUrl);
    req.setRawHeader("User-Agent", "VESC-Tool-OpenMi/3.01 (Android; +https://github.com/Artyri0/vesc_tool)");
    req.setAttribute(QNetworkRequest::FollowRedirectsAttribute, true);

    mTilePending.insert(key, true);
    QNetworkReply *reply = mNet.get(req);
    reply->setProperty("tileKey", key);
    reply->setProperty("tilePath", path);
    reply->setProperty("tileStyle", style);
}

// Clean neutral charcoal dark filter (no purple tint!)
static QImage applyDarkMapFilter(const QImage &src)
{
    QImage img = src.convertToFormat(QImage::Format_RGB32);
    const int h = img.height();
    const int w = img.width();
    for (int y = 0; y < h; ++y) {
        QRgb *line = reinterpret_cast<QRgb *>(img.scanLine(y));
        for (int x = 0; x < w; ++x) {
            QRgb px = line[x];
            int lum = (qRed(px) * 77 + qGreen(px) * 150 + qBlue(px) * 29) >> 8;
            int inv = 255 - lum;
            // Pure neutral graphite ramp with subtle cool slate tone
            int nr = std::max(22, std::min(215, int(inv * 0.82 + 16)));
            int ng = std::max(24, std::min(220, int(inv * 0.84 + 18)));
            int nb = std::max(28, std::min(228, int(inv * 0.88 + 21)));
            line[x] = qRgb(nr, ng, nb);
        }
    }
    return img;
}

void RouteMapItem::onTileReply(QNetworkReply *reply)
{
    QString key = reply->property("tileKey").toString();
    QString path = reply->property("tilePath").toString();
    int style = reply->property("tileStyle").toInt();
    mTilePending.remove(key);

    if (reply->error() == QNetworkReply::NoError) {
        QByteArray data = reply->readAll();
        QImage img;
        if (img.loadFromData(data)) {
            if (style == 1) {
                img = applyDarkMapFilter(img);
            }
            QPixmap pix = QPixmap::fromImage(img);
            mTileRetryAfter.remove(key);
            mTileCache.insert(key, pix);
            mTileOrder.append(key);
            if (mTileOrder.size() > 180) {
                mTileCache.remove(mTileOrder.takeFirst());
            }
            img.save(path, "PNG");
            update();
        }
    } else {
        mTileRetryAfter.insert(key, QDateTime::currentMSecsSinceEpoch() + 8000);
    }
    reply->deleteLater();
}

void RouteMapItem::paint(QPainter *painter)
{
    const double w = width();
    const double h = height();
    if (w <= 1.0 || h <= 1.0) {
        return;
    }

    painter->setRenderHint(QPainter::Antialiasing, true);
    painter->setRenderHint(QPainter::SmoothPixmapTransform, true);

    painter->fillRect(QRectF(0, 0, w, h), mMapStyle == 0 ? QColor(238, 236, 230) : QColor(24, 26, 30));

    painter->save();
    painter->translate(w * 0.5, h * 0.5);
    if (std::abs(mBearingDeg) > 0.05) {
        painter->rotate(-mBearingDeg);
    }

    int tz = int(clampDouble(std::floor(mZoom + 0.35), 3.0, 19.0));
    double scale = std::pow(2.0, mZoom - tz);
    double tilePx = 256.0 * scale;
    int maxTile = (1 << tz);

    double cx = lonToTileX(mCenterLon, tz);
    double cy = latToTileY(mCenterLat, tz);

    // Expand tile coverage radius when rotated so corners stay filled
    double halfR = (std::abs(mBearingDeg) > 0.5) ? (0.5 * std::hypot(w, h)) : (0.5 * std::max(w, h));
    double halfX = (std::abs(mBearingDeg) > 0.5) ? halfR : (w * 0.5);
    double halfY = (std::abs(mBearingDeg) > 0.5) ? halfR : (h * 0.5);

    int minTx = int(std::floor(cx - halfX / tilePx)) - 1;
    int maxTx = int(std::floor(cx + halfX / tilePx)) + 1;
    int minTy = int(std::floor(cy - halfY / tilePx)) - 1;
    int maxTy = int(std::floor(cy + halfY / tilePx)) + 1;

    QPen gridPen(mMapStyle == 0 ? QColor(215, 215, 210) : QColor(36, 40, 46), 1.0);

    for (int ty = minTy; ty <= maxTy; ++ty) {
        if (ty < 0 || ty >= maxTile) continue;
        for (int tx = minTx; tx <= maxTx; ++tx) {
            int wx = ((tx % maxTile) + maxTile) % maxTile;
            double sx = (tx - cx) * tilePx;
            double sy = (ty - cy) * tilePx;
            QRectF dst(sx, sy, tilePx + 0.5, tilePx + 0.5);

            QString key = tileKey(mMapStyle, tz, wx, ty);
            auto it = mTileCache.find(key);
            if (it != mTileCache.end()) {
                painter->drawPixmap(dst, it.value(), QRectF(0, 0, it.value().width(), it.value().height()));
            } else {
                painter->setPen(gridPen);
                painter->drawRect(dst);
                requestTile(mMapStyle, tz, wx, ty);
            }
        }
    }

    auto toLocal = [&](double lat, double lon) -> QPointF {
        return QPointF((lonToTileX(lon, tz) - cx) * tilePx,
                       (latToTileY(lat, tz) - cy) * tilePx);
    };

    // Draw bold XiaomiScooterBase-style heatmap polyline
    if (mPoints.size() >= 2) {
        QPen casingPen(QColor(0, 0, 0, 150), 9.5, Qt::SolidLine, Qt::RoundCap, Qt::RoundJoin);
        QPen gapPen(QColor(130, 130, 130, 140), 2.0, Qt::DashLine, Qt::RoundCap);

        QPointF prevPt = toLocal(mPoints[0].lat, mPoints[0].lon);
        double prevLat = mPoints[0].lat;
        double prevLon = mPoints[0].lon;

        painter->setPen(casingPen);
        for (int i = 1; i < mPoints.size(); ++i) {
            QPointF curPt = toLocal(mPoints[i].lat, mPoints[i].lon);
            double dx = curPt.x() - prevPt.x();
            double dy = curPt.y() - prevPt.y();
            if (dx * dx + dy * dy < 2.25 && i + 1 < mPoints.size()) continue;
            if (haversineMeters(prevLat, prevLon, mPoints[i].lat, mPoints[i].lon) < 500.0) {
                painter->drawLine(prevPt, curPt);
            }
            prevPt = curPt;
            prevLat = mPoints[i].lat;
            prevLon = mPoints[i].lon;
        }

        prevPt = toLocal(mPoints[0].lat, mPoints[0].lon);
        prevLat = mPoints[0].lat;
        prevLon = mPoints[0].lon;
        double prevNorm = metricNorm(mPoints[0]);

        for (int i = 1; i < mPoints.size(); ++i) {
            QPointF curPt = toLocal(mPoints[i].lat, mPoints[i].lon);
            double dx = curPt.x() - prevPt.x();
            double dy = curPt.y() - prevPt.y();
            if (dx * dx + dy * dy < 2.25 && i + 1 < mPoints.size()) continue;
            double curNorm = metricNorm(mPoints[i]);
            if (haversineMeters(prevLat, prevLon, mPoints[i].lat, mPoints[i].lon) >= 500.0) {
                painter->setPen(gapPen);
                painter->drawLine(prevPt, curPt);
            } else {
                QColor c = heatColor(0.5 * (prevNorm + curNorm));
                painter->setPen(QPen(c, 6.0, Qt::SolidLine, Qt::RoundCap, Qt::RoundJoin));
                painter->drawLine(prevPt, curPt);
            }
            prevPt = curPt;
            prevLat = mPoints[i].lat;
            prevLon = mPoints[i].lon;
            prevNorm = curNorm;
        }

        // Start (green) & end (red) pins
        QPointF pStart = toLocal(mPoints.first().lat, mPoints.first().lon);
        painter->setPen(QPen(Qt::white, 2.0));
        painter->setBrush(QColor(76, 175, 80));
        painter->drawEllipse(pStart, 6.0, 6.0);

        QPointF pEnd = toLocal(mPoints.last().lat, mPoints.last().lon);
        painter->setPen(QPen(Qt::white, 2.0));
        painter->setBrush(QColor(244, 67, 54));
        painter->drawEllipse(pEnd, 6.0, 6.0);
    }

    // Live GPS dot + accuracy circle + heading arrow
    if (mHasGpsFix) {
        QPointF gPt = toLocal(mGpsLat, mGpsLon);
        if (mGpsAccM > 2.0 && mGpsAccM < 120.0) {
            double metersPerPx = 156543.03392 * std::cos(mGpsLat * M_PI / 180.0) / std::pow(2.0, mZoom);
            double accPx = clampDouble(mGpsAccM / std::max(0.05, metersPerPx), 12.0, 64.0);
            painter->setPen(QPen(QColor(33, 150, 243, 100), 1.2));
            painter->setBrush(QColor(33, 150, 243, 35));
            painter->drawEllipse(gPt, accPx, accPx);
        }

        if (mHasHeading && mGpsSpeedKmh > 1.5) {
            painter->save();
            painter->translate(gPt);
            painter->rotate(mGpsHeadingDeg);
            QPolygonF arrow;
            arrow << QPointF(0, -15) << QPointF(6, -5) << QPointF(-6, -5);
            painter->setPen(Qt::NoPen);
            painter->setBrush(QColor(33, 150, 243));
            painter->drawPolygon(arrow);
            painter->restore();
        }

        painter->setPen(QPen(Qt::white, 2.5));
        painter->setBrush(QColor(33, 150, 243));
        painter->drawEllipse(gPt, 7.5, 7.5);
    }

    painter->restore();
}
