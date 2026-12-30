/*
    Copyright 2026 OpenMi-VESC

    This file is part of VESC Tool.

    VESC Tool is free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.
*/

#ifndef ROUTEMAPITEM_H
#define ROUTEMAPITEM_H

#include <QQuickPaintedItem>
#include <QPainter>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QHash>
#include <QVector>
#include <QPixmap>
#include <QDateTime>
#include <QString>
#include <QTimer>

#ifdef HAS_POS
#include <QGeoPositionInfoSource>
#include <QGeoPositionInfo>
#endif

struct RouteTrackPoint {
    double lat = 0.0;
    double lon = 0.0;
    double speedKmh = 0.0;
    double gpsSpeedKmh = 0.0;
    double powerW = 0.0;
    double currentIn = 0.0;
    double tempMos = 0.0;
    double whPerKm = 0.0;
    double vIn = 0.0;
    double whUsed = 0.0;
    double distM = 0.0;
};

class RouteMapItem : public QQuickPaintedItem
{
    Q_OBJECT
    Q_PROPERTY(int heatMode READ heatMode WRITE setHeatMode NOTIFY heatModeChanged)
    Q_PROPERTY(int mapStyle READ mapStyle WRITE setMapStyle NOTIFY mapStyleChanged)
    Q_PROPERTY(bool followGps READ followGps WRITE setFollowGps NOTIFY followGpsChanged)
    Q_PROPERTY(bool autoRotate READ autoRotate WRITE setAutoRotate NOTIFY bearingChanged)
    Q_PROPERTY(double bearingDeg READ bearingDeg NOTIFY bearingChanged)
    Q_PROPERTY(bool recording READ recording WRITE setRecording NOTIFY recordingChanged)
    Q_PROPERTY(bool hasGpsFix READ hasGpsFix NOTIFY gpsChanged)
    Q_PROPERTY(double gpsSpeedKmh READ gpsSpeedKmh NOTIFY gpsChanged)
    Q_PROPERTY(double escSpeedKmh READ escSpeedKmh NOTIFY telemetryChanged)
    Q_PROPERTY(double gpsAccuracyM READ gpsAccuracyM NOTIFY gpsChanged)
    Q_PROPERTY(int pointCount READ pointCount NOTIFY trackStatsChanged)
    Q_PROPERTY(double distanceKm READ distanceKm NOTIFY trackStatsChanged)
    Q_PROPERTY(double energyWh READ energyWh NOTIFY trackStatsChanged)
    Q_PROPERTY(double avgWhPerKm READ avgWhPerKm NOTIFY trackStatsChanged)
    Q_PROPERTY(double maxSpeedKmh READ maxSpeedKmh NOTIFY trackStatsChanged)
    Q_PROPERTY(double maxPowerW READ maxPowerW NOTIFY trackStatsChanged)
    Q_PROPERTY(double maxTempMos READ maxTempMos NOTIFY trackStatsChanged)
    Q_PROPERTY(double minVoltage READ minVoltage NOTIFY trackStatsChanged)
    Q_PROPERTY(QString statusMessage READ statusMessage NOTIFY statusMessageChanged)
    Q_PROPERTY(QString legendMin READ legendMin NOTIFY heatModeChanged)
    Q_PROPERTY(QString legendMax READ legendMax NOTIFY heatModeChanged)
    Q_PROPERTY(QString legendUnit READ legendUnit NOTIFY heatModeChanged)

public:
    explicit RouteMapItem(QQuickItem *parent = nullptr);
    ~RouteMapItem() override;

    void paint(QPainter *painter) override;

    int heatMode() const { return mHeatMode; }
    void setHeatMode(int mode);

    int mapStyle() const { return mMapStyle; }
    void setMapStyle(int style);

    bool followGps() const { return mFollowGps; }
    void setFollowGps(bool follow);

    bool autoRotate() const { return mAutoRotate; }
    void setAutoRotate(bool enabled);
    double bearingDeg() const { return mBearingDeg; }

    bool recording() const { return mRecording; }
    void setRecording(bool rec);

    bool hasGpsFix() const { return mHasGpsFix; }
    double gpsSpeedKmh() const { return mGpsSpeedKmh; }
    double escSpeedKmh() const { return mLastSampleSpeed; }
    double gpsAccuracyM() const { return mGpsAccM; }

    int pointCount() const { return mPoints.size(); }
    double distanceKm() const { return mDistanceKm; }
    double energyWh() const { return mEnergyWh; }
    double avgWhPerKm() const { return mAvgWhPerKm; }
    double maxSpeedKmh() const { return mMaxSpeedKmh; }
    double maxPowerW() const { return mMaxPowerW; }
    double maxTempMos() const { return mMaxTempMos; }
    double minVoltage() const { return mMinVoltage; }
    QString statusMessage() const { return mStatusMessage; }

    QString legendMin() const;
    QString legendMax() const;
    QString legendUnit() const;

    Q_INVOKABLE void startGps(bool enable);
    Q_INVOKABLE void addLiveTelemetry(double speedKmh, double vIn, double currentIn,
                                      double tempMos, double whUsed, double tachoMeters);
    Q_INVOKABLE void clearTrack();
    Q_INVOKABLE void fitTrack();
    Q_INVOKABLE void centerOnGps();
    Q_INVOKABLE void panBy(double dx, double dy);
    Q_INVOKABLE void zoomAt(double deltaZoom, double sx, double sy);
    Q_INVOKABLE void rotateBy(double deltaDeg);
    Q_INVOKABLE void resetNorth();
    Q_INVOKABLE bool loadCsvFile(QString filePath);

signals:
    void heatModeChanged();
    void mapStyleChanged();
    void followGpsChanged();
    void bearingChanged();
    void recordingChanged();
    void gpsChanged();
    void telemetryChanged();
    void trackStatsChanged();
    void statusMessageChanged();

private slots:
    void onTileReply(QNetworkReply *reply);
    void onGpsPollTick();

private:
    void processFix(double lat, double lon, double speedMs, bool hasSpeed,
                    double bearingDeg, bool hasBearing, double accM, bool isGps);
    static double lonToTileX(double lon, double zoom);
    static double latToTileY(double lat, double zoom);
    static double tileXToLon(double tx, double zoom);
    static double tileYToLat(double ty, double zoom);
    static double haversineMeters(double lat1, double lon1, double lat2, double lon2);
    static double bearingBetween(double lat1, double lon1, double lat2, double lon2);
    static QColor heatColor(double t);

    double metricNorm(const RouteTrackPoint &pt) const;
    QString tileKey(int style, int z, int x, int y) const;
    QString tileCachePath(int style, int z, int x, int y) const;
    void requestTile(int style, int z, int x, int y);
    void recomputeStats();
    void setStatus(const QString &msg);

    QNetworkAccessManager mNet;
    QString mCacheDir;
    QHash<QString, QPixmap> mTileCache;
    QVector<QString> mTileOrder;
    QHash<QString, bool> mTilePending;
    QHash<QString, qint64> mTileRetryAfter;

    QVector<RouteTrackPoint> mPoints;

    double mCenterLat = 50.4501;
    double mCenterLon = 30.5234;
    double mZoom = 16.0;
    double mBearingDeg = 0.0;
    bool mAutoRotate = false;

    int mHeatMode = 0;   // 0=Speed, 1=Power, 2=I_bat, 3=Tmos, 4=Wh/km
    int mMapStyle = 0;   // 0=OSM Mapnik (default), 1=Dark Charcoal, 2=Esri Satellite
    bool mFollowGps = true;
    bool mRecording = false;

    bool mHasGpsFix = false;
    double mGpsLat = 0.0;
    double mGpsLon = 0.0;
    double mGpsSpeedKmh = 0.0;
    double mGpsHeadingDeg = 0.0;
    bool mHasHeading = false;
    double mGpsAccM = 0.0;
    bool mGpsIsSat = false;
    qint64 mLastGpsMs = 0;
    qint64 mLastHighAccMs = 0;
    qint64 mLastNativeSeq = 0;
    QTimer mGpsPollTimer;

    double mLiveBaseWh = -1.0;
    double mLastSampleSpeed = 0.0;
    double mLastSampleVIn = 0.0;
    double mLastSampleIIn = 0.0;
    double mLastSampleTMos = 0.0;
    double mLastSampleWh = 0.0;
    double mLastSampleTacho = 0.0;
    bool mHasLiveTelemetry = false;

    double mDistanceKm = 0.0;
    double mEnergyWh = 0.0;
    double mAvgWhPerKm = 0.0;
    double mMaxSpeedKmh = 0.0;
    double mMaxPowerW = 0.0;
    double mMaxTempMos = 0.0;
    double mMinVoltage = 0.0;
    QString mStatusMessage = QStringLiteral("Поиск GPS...");

#ifdef HAS_POS
    QGeoPositionInfoSource *mPosSource = nullptr;
#endif
};

#endif // ROUTEMAPITEM_H
