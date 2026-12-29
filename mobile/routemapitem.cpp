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
#include <QSslSocket>
#include <QStandardPaths>
#include <QTextStream>
#include <QUrl>
#include <algorithm>
#include <cmath>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

static inline double clampDouble(double v, double lo, double hi) {
    return (v < lo) ? lo : ((v > hi) ? hi : v);
}

RouteMapItem::RouteMapItem(QQuickItem *parent)
    : QQuickPaintedItem(parent)
{
    setAntialiasing(true);
    setOpaquePainting(true);

    mUseHttps = QSslSocket::supportsSsl();
    mCacheDir = QStandardPaths::writableLocation(QStandardPaths::CacheLocation) + "/openmi_map_tiles_v3";
    QDir().mkpath(mCacheDir);

    connect(&mNet, &QNetworkAccessManager::finished, this, &RouteMapItem::onTileReply);
}

RouteMapItem::~RouteMapItem()
{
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

QColor RouteMapItem::heatColor(double t)
{
    t = clampDouble(t, 0.0, 1.0);
    struct Stop { double p; int r; int g; int b; };
    static const Stop stops[5] = {
        { 0.00,  59, 130, 246 }, // Blue
        { 0.25,   6, 182, 212 }, // Cyan
        { 0.50,  16, 185, 129 }, // Emerald
        { 0.75, 245, 158,  11 }, // Amber
        { 1.00, 239,  68,  68 }  // Red
    };

    for (int i = 0; i < 4; ++i) {
        if (t <= stops[i + 1].p) {
            double f = (t - stops[i].p) / (stops[i + 1].p - stops[i].p);
            int r = int(stops[i].r + f * (stops[i + 1].r - stops[i].r));
            int g = int(stops[i].g + f * (stops[i + 1].g - stops[i].g));
            int b = int(stops[i].b + f * (stops[i + 1].b - stops[i].b));
            return QColor(r, g, b);
        }
    }
    return QColor(239, 68, 68);
}

double RouteMapItem::metricNorm(const RouteTrackPoint &pt) const
{
    switch (mHeatMode) {
    case 0: return clampDouble(pt.speedKmh / 35.0, 0.0, 1.0);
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
    case 0: return QStringLiteral("35+");
    case 1: return QStringLiteral("1100+");
    case 2: return QStringLiteral("30+");
    case 3: return QStringLiteral("65+");
    case 4: return QStringLiteral("40+");
    default: return QStringLiteral("35+");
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

void RouteMapItem::setRecording(bool rec)
{
    if (mRecording != rec) {
        mRecording = rec;
        if (mRecording) {
            mLiveBaseWh = -1.0;
            startGps(true);
            setStatus(QStringLiteral("Recording route"));
        } else {
            setStatus(QStringLiteral("Saved %1 pts").arg(mPoints.size()));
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

void RouteMapItem::startGps(bool enable)
{
#ifdef HAS_POS
    if (enable) {
        if (!mPosSource) {
            mPosSource = QGeoPositionInfoSource::createDefaultSource(this);
            if (mPosSource) {
                // Prefer high-accuracy satellite GNSS, fall back to all methods
                mPosSource->setPreferredPositioningMethods(QGeoPositionInfoSource::SatellitePositioningMethods);
                connect(mPosSource, &QGeoPositionInfoSource::positionUpdated,
                        this, [this](const QGeoPositionInfo &info) {
                    if (!info.isValid() || !info.coordinate().isValid()) {
                        return;
                    }
                    double lat = info.coordinate().latitude();
                    double lon = info.coordinate().longitude();
                    if (std::abs(lat) < 0.0001 && std::abs(lon) < 0.0001) {
                        return;
                    }

                    double acc = 999.0;
                    if (info.hasAttribute(QGeoPositionInfo::HorizontalAccuracy)) {
                        acc = info.attribute(QGeoPositionInfo::HorizontalAccuracy);
                    }

                    qint64 nowMs = QDateTime::currentMSecsSinceEpoch();
                    double rawSpdKmh = -1.0;
                    if (info.hasAttribute(QGeoPositionInfo::GroundSpeed)) {
                        double gs = info.attribute(QGeoPositionInfo::GroundSpeed);
                        if (!std::isnan(gs) && gs >= 0.0 && gs < 55.0) {
                            rawSpdKmh = gs * 3.6;
                        }
                    }

                    // Fallback speed from displacement if GroundSpeed attribute unavailable
                    if (rawSpdKmh < 0.0 && mHasGpsFix && mLastGpsMs > 0) {
                        double dtSec = (nowMs - mLastGpsMs) / 1000.0;
                        if (dtSec >= 0.2 && dtSec <= 5.0) {
                            double dM = haversineMeters(mGpsLat, mGpsLon, lat, lon);
                            if (dM > std::max(1.2, acc * 0.25)) {
                                rawSpdKmh = (dM / dtSec) * 3.6;
                            } else {
                                rawSpdKmh = 0.0;
                            }
                        }
                    }

                    if (rawSpdKmh >= 0.0) {
                        if (rawSpdKmh < 0.8) {
                            mGpsSpeedKmh = 0.0;
                        } else if (!mHasGpsFix || mGpsSpeedKmh < 0.5) {
                            mGpsSpeedKmh = rawSpdKmh;
                        } else {
                            // Light EMA to kill single-frame GNSS jitter while keeping instant response
                            mGpsSpeedKmh = 0.55 * rawSpdKmh + 0.45 * mGpsSpeedKmh;
                        }
                    }

                    bool firstFix = !mHasGpsFix;
                    mHasGpsFix = true;
                    mGpsLat = lat;
                    mGpsLon = lon;
                    mGpsAccM = (acc < 900.0) ? acc : 0.0;
                    mLastGpsMs = nowMs;
                    emit gpsChanged();

                    if (firstFix || mFollowGps) {
                        mCenterLat = lat;
                        mCenterLon = lon;
                        if (firstFix && mZoom < 16.0) {
                            mZoom = 16.5;
                        }
                    }

                    // High-precision point filtering: <= 25 m ideal, <= 45 m if first point
                    double maxAcc = mPoints.isEmpty() ? 45.0 : 25.0;
                    if (mRecording && acc <= maxAcc) {
                        bool accept = mPoints.isEmpty();
                        double segDist = 0.0;
                        if (!accept) {
                            segDist = haversineMeters(mPoints.last().lat, mPoints.last().lon, lat, lon);
                            // High precision: 1.5 m step (or 2.5 m when moving fast)
                            double minStep = (mGpsSpeedKmh > 18.0) ? 2.2 : 1.5;
                            accept = (segDist >= minStep);
                        }
                        if (accept) {
                            RouteTrackPoint pt;
                            pt.lat = lat;
                            pt.lon = lon;
                            pt.gpsSpeedKmh = mGpsSpeedKmh;
                            pt.speedKmh = (mGpsSpeedKmh > 0.5) ? mGpsSpeedKmh : (mHasLiveTelemetry ? mLastSampleSpeed : 0.0);
                            pt.vIn = mHasLiveTelemetry ? mLastSampleVIn : 0.0;
                            pt.currentIn = mHasLiveTelemetry ? mLastSampleIIn : 0.0;
                            pt.powerW = std::max(0.0, pt.vIn * pt.currentIn);
                            pt.tempMos = mHasLiveTelemetry ? mLastSampleTMos : 0.0;
                            if (mHasLiveTelemetry) {
                                if (mLiveBaseWh < 0.0) mLiveBaseWh = mLastSampleWh;
                                pt.whUsed = std::max(0.0, mLastSampleWh - mLiveBaseWh);
                            }
                            pt.distM = mPoints.isEmpty() ? 0.0 : (mPoints.last().distM + (segDist < 500.0 ? segDist : 0.0));

                            // Tight 45 m sliding window for responsive hill/sprint Wh/km
                            pt.whPerKm = 0.0;
                            for (int k = mPoints.size() - 1; k >= 0; --k) {
                                double dM = pt.distM - mPoints[k].distM;
                                if (dM >= 45.0) {
                                    double dWh = pt.whUsed - mPoints[k].whUsed;
                                    pt.whPerKm = clampDouble(dWh / (dM / 1000.0), 0.0, 60.0);
                                    break;
                                }
                            }

                            mPoints.append(pt);
                            recomputeStats();
                        }
                    }

                    if (!mRecording && mPoints.isEmpty()) {
                        setStatus(QStringLiteral("GNSS ±%1 m").arg(int(std::round(mGpsAccM))));
                    }
                    update();
                });

                // Request fastest GNSS updates (250 ms; Android delivers max supported 1–5 Hz)
                mPosSource->setUpdateInterval(250);
                mPosSource->startUpdates();
                setStatus(QStringLiteral("Searching for satellites"));
            } else {
                setStatus(QStringLiteral("GNSS unavailable"));
            }
        } else {
            mPosSource->startUpdates();
        }
    } else {
        if (mPosSource && !mRecording) {
            mPosSource->stopUpdates();
        }
    }
#else
    Q_UNUSED(enable)
    setStatus(QStringLiteral("Positioning disabled"));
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
    setStatus(mHasGpsFix ? QStringLiteral("GNSS ±%1 m").arg(int(std::round(mGpsAccM)))
                         : QStringLiteral("Track cleared"));
    update();
}

void RouteMapItem::centerOnGps()
{
    if (mHasGpsFix) {
        mCenterLat = mGpsLat;
        mCenterLon = mGpsLon;
        if (mZoom < 16.0) {
            mZoom = 16.5;
        }
        setFollowGps(true);
        update();
    } else {
        startGps(true);
    }
}

void RouteMapItem::fitTrack()
{
    if (mPoints.isEmpty()) {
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

    double w = std::max(100.0, width() * 0.8);
    double h = std::max(100.0, height() * 0.6);

    double bestZoom = 16.5;
    for (double z = 18.0; z >= 4.0; z -= 0.25) {
        double dx = std::abs(lonToTileX(maxLon, z) - lonToTileX(minLon, z)) * 256.0;
        double dy = std::abs(latToTileY(minLat, z) - latToTileY(maxLat, z)) * 256.0;
        if (dx <= w && dy <= h) {
            bestZoom = z;
            break;
        }
    }
    mZoom = clampDouble(bestZoom, 4.0, 18.0);
    update();
}

void RouteMapItem::panBy(double dx, double dy)
{
    if (mFollowGps) {
        setFollowGps(false);
    }
    double cx = lonToTileX(mCenterLon, mZoom) - dx / 256.0;
    double cy = latToTileY(mCenterLat, mZoom) - dy / 256.0;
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

    double oldCx = lonToTileX(mCenterLon, mZoom);
    double oldCy = latToTileY(mCenterLat, mZoom);
    double anchorLon = tileXToLon(oldCx + (sx - width() * 0.5) / 256.0, mZoom);
    double anchorLat = tileYToLat(oldCy + (sy - height() * 0.5) / 256.0, mZoom);

    mZoom = newZoom;
    double newAnchorX = lonToTileX(anchorLon, mZoom);
    double newAnchorY = latToTileY(anchorLat, mZoom);
    double newCx = newAnchorX - (sx - width() * 0.5) / 256.0;
    double newCy = newAnchorY - (sy - height() * 0.5) / 256.0;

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
        setStatus(QStringLiteral("Cannot open CSV"));
        return false;
    }

    QTextStream in(&file);
    if (in.atEnd()) {
        setStatus(QStringLiteral("Empty CSV"));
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
        setStatus(QStringLiteral("No GPS columns in CSV"));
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
        pt.speedKmh = (gSpd > 0.5) ? gSpd : eSpd;

        double wh = valAt(iWh);
        if (baseWh < 0.0) baseWh = wh;
        pt.whUsed = std::max(0.0, wh - baseWh);
        pt.distM = cumDist;

        pt.whPerKm = 0.0;
        for (int k = loaded.size() - 1; k >= 0; --k) {
            double dM = pt.distM - loaded[k].distM;
            if (dM >= 45.0) {
                double dWh = pt.whUsed - loaded[k].whUsed;
                pt.whPerKm = clampDouble(dWh / (dM / 1000.0), 0.0, 60.0);
                break;
            }
        }

        loaded.append(pt);
    }

    if (loaded.isEmpty()) {
        setStatus(QStringLiteral("No valid GPS points"));
        return false;
    }

    mPoints = loaded;
    recomputeStats();
    fitTrack();
    setStatus(QStringLiteral("%1 · %2 pts").arg(QFileInfo(filePath).fileName()).arg(mPoints.size()));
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
            if (mTileOrder.size() > 160) {
                mTileCache.remove(mTileOrder.takeFirst());
            }
            return;
        }
    }

    if (mTilePending.size() >= 14) {
        return;
    }

    // Free, no-API-key tile servers:
    // style 0: OSM with client-side Dark cartographic filter
    // style 1: OSM standard Light
    // style 2: Esri World Imagery Satellite (note: {z}/{y}/{x})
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

static QImage applyDarkMapFilter(const QImage &src)
{
    QImage img = src.convertToFormat(QImage::Format_RGB32);
    const int h = img.height();
    const int w = img.width();
    for (int y = 0; y < h; ++y) {
        QRgb *line = reinterpret_cast<QRgb *>(img.scanLine(y));
        for (int x = 0; x < w; ++x) {
            QRgb px = line[x];
            int ir = 255 - qRed(px);
            int ig = 255 - qGreen(px);
            int ib = 255 - qBlue(px);
            int gray = (ir * 77 + ig * 150 + ib * 29) >> 8;
            int nr = std::max(20, std::min(220, int((gray * 72 + ir * 28) / 100.0 * 0.90 + 14)));
            int ng = std::max(22, std::min(225, int((gray * 72 + ig * 28) / 100.0 * 0.93 + 16)));
            int nb = std::max(26, std::min(235, int((gray * 72 + ib * 28) / 100.0 * 0.98 + 20)));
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
            if (style == 0) {
                img = applyDarkMapFilter(img);
            }
            QPixmap pix = QPixmap::fromImage(img);
            mTileRetryAfter.remove(key);
            mTileCache.insert(key, pix);
            mTileOrder.append(key);
            if (mTileOrder.size() > 160) {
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

    painter->fillRect(QRectF(0, 0, w, h), mMapStyle == 0 ? QColor(17, 19, 23) : QColor(236, 238, 241));

    int tz = int(clampDouble(std::floor(mZoom + 0.35), 3.0, 19.0));
    double scale = std::pow(2.0, mZoom - tz);
    double tilePx = 256.0 * scale;
    int maxTile = (1 << tz);

    double cx = lonToTileX(mCenterLon, tz);
    double cy = latToTileY(mCenterLat, tz);

    int minTx = int(std::floor(cx - (w * 0.5) / tilePx)) - 1;
    int maxTx = int(std::floor(cx + (w * 0.5) / tilePx)) + 1;
    int minTy = int(std::floor(cy - (h * 0.5) / tilePx)) - 1;
    int maxTy = int(std::floor(cy + (h * 0.5) / tilePx)) + 1;

    QPen gridPen(mMapStyle == 0 ? QColor(28, 32, 39) : QColor(214, 218, 224), 1.0);

    for (int ty = minTy; ty <= maxTy; ++ty) {
        if (ty < 0 || ty >= maxTile) continue;
        for (int tx = minTx; tx <= maxTx; ++tx) {
            int wx = ((tx % maxTile) + maxTile) % maxTile;
            double sx = w * 0.5 + (tx - cx) * tilePx;
            double sy = h * 0.5 + (ty - cy) * tilePx;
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

    auto toScreen = [&](double lat, double lon) -> QPointF {
        double sx = w * 0.5 + (lonToTileX(lon, tz) - cx) * tilePx;
        double sy = h * 0.5 + (latToTileY(lat, tz) - cy) * tilePx;
        return QPointF(sx, sy);
    };

    // Draw route heatmap
    if (mPoints.size() >= 2) {
        QPen casingPen(QColor(0, 0, 0, 170), 8.0, Qt::SolidLine, Qt::RoundCap, Qt::RoundJoin);
        QPen gapPen(QColor(156, 163, 175, 110), 2.0, Qt::DashLine, Qt::RoundCap);

        QPointF prevPt = toScreen(mPoints[0].lat, mPoints[0].lon);
        double prevLat = mPoints[0].lat;
        double prevLon = mPoints[0].lon;

        painter->setPen(casingPen);
        for (int i = 1; i < mPoints.size(); ++i) {
            QPointF curPt = toScreen(mPoints[i].lat, mPoints[i].lon);
            double dx = curPt.x() - prevPt.x();
            double dy = curPt.y() - prevPt.y();
            if (dx * dx + dy * dy < 2.25 && i + 1 < mPoints.size()) {
                continue;
            }
            if (haversineMeters(prevLat, prevLon, mPoints[i].lat, mPoints[i].lon) < 500.0) {
                painter->drawLine(prevPt, curPt);
            }
            prevPt = curPt;
            prevLat = mPoints[i].lat;
            prevLon = mPoints[i].lon;
        }

        prevPt = toScreen(mPoints[0].lat, mPoints[0].lon);
        prevLat = mPoints[0].lat;
        prevLon = mPoints[0].lon;
        double prevNorm = metricNorm(mPoints[0]);

        for (int i = 1; i < mPoints.size(); ++i) {
            QPointF curPt = toScreen(mPoints[i].lat, mPoints[i].lon);
            double dx = curPt.x() - prevPt.x();
            double dy = curPt.y() - prevPt.y();
            if (dx * dx + dy * dy < 2.25 && i + 1 < mPoints.size()) {
                continue;
            }
            double curNorm = metricNorm(mPoints[i]);
            if (haversineMeters(prevLat, prevLon, mPoints[i].lat, mPoints[i].lon) >= 500.0) {
                painter->setPen(gapPen);
                painter->drawLine(prevPt, curPt);
            } else {
                QColor c = heatColor(0.5 * (prevNorm + curNorm));
                painter->setPen(QPen(c, 4.5, Qt::SolidLine, Qt::RoundCap, Qt::RoundJoin));
                painter->drawLine(prevPt, curPt);
            }
            prevPt = curPt;
            prevLat = mPoints[i].lat;
            prevLon = mPoints[i].lon;
            prevNorm = curNorm;
        }

        // Start & end pins
        QPointF pStart = toScreen(mPoints.first().lat, mPoints.first().lon);
        painter->setPen(QPen(QColor(243, 244, 246), 2.0));
        painter->setBrush(QColor(16, 185, 129));
        painter->drawEllipse(pStart, 5.5, 5.5);

        QPointF pEnd = toScreen(mPoints.last().lat, mPoints.last().lon);
        painter->setPen(QPen(QColor(243, 244, 246), 2.0));
        painter->setBrush(QColor(239, 68, 68));
        painter->drawEllipse(pEnd, 5.5, 5.5);
    }

    // Live GNSS position marker + accuracy ring
    if (mHasGpsFix) {
        QPointF gPt = toScreen(mGpsLat, mGpsLon);
        if (mGpsAccM > 2.0 && mGpsAccM < 80.0) {
            double metersPerPx = 156543.03392 * std::cos(mGpsLat * M_PI / 180.0) / std::pow(2.0, mZoom);
            double accPx = clampDouble(mGpsAccM / std::max(0.05, metersPerPx), 10.0, 64.0);
            painter->setPen(QPen(QColor(59, 130, 246, 90), 1.0));
            painter->setBrush(QColor(59, 130, 246, 32));
            painter->drawEllipse(gPt, accPx, accPx);
        }
        painter->setPen(QPen(QColor(243, 244, 246), 2.5));
        painter->setBrush(QColor(59, 130, 246));
        painter->drawEllipse(gPt, 6.5, 6.5);
    }
}
