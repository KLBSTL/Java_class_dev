package com.example.hkoweather.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 对应 weather_daily 表：一行 = 站点 + 日期。 */
public class WeatherDaily {

    private Long id;
    private String stationCode;
    private String stationName;
    private LocalDate obsDate;
    private BigDecimal maxtC;
    private BigDecimal tempC;
    private BigDecimal mintC;
    private BigDecimal rhPct;
    private BigDecimal mslpHpa;
    private String missingFields;
    private String sourceUrl;
    private Long collectLogId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getStationCode() { return stationCode; }
    public void setStationCode(String stationCode) { this.stationCode = stationCode; }

    public String getStationName() { return stationName; }
    public void setStationName(String stationName) { this.stationName = stationName; }

    public LocalDate getObsDate() { return obsDate; }
    public void setObsDate(LocalDate obsDate) { this.obsDate = obsDate; }

    public BigDecimal getMaxtC() { return maxtC; }
    public void setMaxtC(BigDecimal maxtC) { this.maxtC = maxtC; }

    public BigDecimal getTempC() { return tempC; }
    public void setTempC(BigDecimal tempC) { this.tempC = tempC; }

    public BigDecimal getMintC() { return mintC; }
    public void setMintC(BigDecimal mintC) { this.mintC = mintC; }

    public BigDecimal getRhPct() { return rhPct; }
    public void setRhPct(BigDecimal rhPct) { this.rhPct = rhPct; }

    public BigDecimal getMslpHpa() { return mslpHpa; }
    public void setMslpHpa(BigDecimal mslpHpa) { this.mslpHpa = mslpHpa; }

    public String getMissingFields() { return missingFields; }
    public void setMissingFields(String missingFields) { this.missingFields = missingFields; }

    public String getSourceUrl() { return sourceUrl; }
    public void setSourceUrl(String sourceUrl) { this.sourceUrl = sourceUrl; }

    public Long getCollectLogId() { return collectLogId; }
    public void setCollectLogId(Long collectLogId) { this.collectLogId = collectLogId; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
