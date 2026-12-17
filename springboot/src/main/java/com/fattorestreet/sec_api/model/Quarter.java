package com.fattorestreet.sec_api.model;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;

@Entity
@Audited
@Table(name = "quarters", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"asset_id", "year", "quarter"})
})
public class Quarter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private LocalDate periodEnd;

    private LocalDate periodStart;

    private Integer year;

    private Integer quarter;

    // Income Statement
    private Long revenues;
    private Long netIncomeLoss;
    private Long operatingIncomeLoss;
    private Long grossProfit;
    private Double earningsPerShareBasic;
    private Double earningsPerShareDiluted;

    // Balance Sheet
    private Long assets;
    private Long liabilities;
    private Long stockholdersEquity;
    private Long cashAndCashEquivalentsAtCarryingValue;
    private Long accountsReceivableNetCurrent;
    private Long inventoryNet;

    // Cash Flow
    private Long netCashProvidedByUsedInOperatingActivities;
    private Long paymentsOfDividends;
    private Long paymentsForRepurchaseOfCommonStock;

    /**
     * Provenance of each figure above, keyed by its Java field name ({@code "revenues"}, ...). A
     * figure that is set has an entry; one that is null has none. Stored as jsonb.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "field_sources")
    private Map<String, FieldSource> fieldSources = new HashMap<>();

    @ManyToOne
    @JoinColumn(name = "asset_id")
    private Asset asset;

    // --- getters and setters ---
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public LocalDate getPeriodEnd() {
        return periodEnd;
    }

    public void setPeriodEnd(LocalDate periodEnd) {
        this.periodEnd = periodEnd;
    }

    public LocalDate getPeriodStart() {
        return periodStart;
    }

    public void setPeriodStart(LocalDate periodStart) {
        this.periodStart = periodStart;
    }

    public Integer getYear() {
        return year;
    }

    public void setYear(Integer year) {
        this.year = year;
    }

    public Integer getQuarter() {
        return quarter;
    }

    public void setQuarter(Integer quarter) {
        this.quarter = quarter;
    }

    public Long getRevenues() {
        return revenues;
    }

    public void setRevenues(Long revenues) {
        this.revenues = revenues;
    }

    public Long getNetIncomeLoss() {
        return netIncomeLoss;
    }

    public void setNetIncomeLoss(Long netIncomeLoss) {
        this.netIncomeLoss = netIncomeLoss;
    }

    public Long getOperatingIncomeLoss() {
        return operatingIncomeLoss;
    }

    public void setOperatingIncomeLoss(Long operatingIncomeLoss) {
        this.operatingIncomeLoss = operatingIncomeLoss;
    }

    public Long getGrossProfit() {
        return grossProfit;
    }

    public void setGrossProfit(Long grossProfit) {
        this.grossProfit = grossProfit;
    }

    public Double getEarningsPerShareBasic() {
        return earningsPerShareBasic;
    }

    public void setEarningsPerShareBasic(Double earningsPerShareBasic) {
        this.earningsPerShareBasic = earningsPerShareBasic;
    }

    public Double getEarningsPerShareDiluted() {
        return earningsPerShareDiluted;
    }

    public void setEarningsPerShareDiluted(Double earningsPerShareDiluted) {
        this.earningsPerShareDiluted = earningsPerShareDiluted;
    }

    public Long getAssets() {
        return assets;
    }

    public void setAssets(Long assets) {
        this.assets = assets;
    }

    public Long getLiabilities() {
        return liabilities;
    }

    public void setLiabilities(Long liabilities) {
        this.liabilities = liabilities;
    }

    public Long getStockholdersEquity() {
        return stockholdersEquity;
    }

    public void setStockholdersEquity(Long stockholdersEquity) {
        this.stockholdersEquity = stockholdersEquity;
    }

    public Long getCashAndCashEquivalentsAtCarryingValue() {
        return cashAndCashEquivalentsAtCarryingValue;
    }

    public void setCashAndCashEquivalentsAtCarryingValue(Long cashAndCashEquivalentsAtCarryingValue) {
        this.cashAndCashEquivalentsAtCarryingValue = cashAndCashEquivalentsAtCarryingValue;
    }

    public Long getAccountsReceivableNetCurrent() {
        return accountsReceivableNetCurrent;
    }

    public void setAccountsReceivableNetCurrent(Long accountsReceivableNetCurrent) {
        this.accountsReceivableNetCurrent = accountsReceivableNetCurrent;
    }

    public Long getInventoryNet() {
        return inventoryNet;
    }

    public void setInventoryNet(Long inventoryNet) {
        this.inventoryNet = inventoryNet;
    }

    public Long getNetCashProvidedByUsedInOperatingActivities() {
        return netCashProvidedByUsedInOperatingActivities;
    }

    public void setNetCashProvidedByUsedInOperatingActivities(Long netCashProvidedByUsedInOperatingActivities) {
        this.netCashProvidedByUsedInOperatingActivities = netCashProvidedByUsedInOperatingActivities;
    }

    public Long getPaymentsOfDividends() {
        return paymentsOfDividends;
    }

    public void setPaymentsOfDividends(Long paymentsOfDividends) {
        this.paymentsOfDividends = paymentsOfDividends;
    }

    public Long getPaymentsForRepurchaseOfCommonStock() {
        return paymentsForRepurchaseOfCommonStock;
    }

    public void setPaymentsForRepurchaseOfCommonStock(Long paymentsForRepurchaseOfCommonStock) {
        this.paymentsForRepurchaseOfCommonStock = paymentsForRepurchaseOfCommonStock;
    }

    public Asset getAsset() {
        return asset;
    }

    public void setAsset(Asset asset) {
        this.asset = asset;
    }

    public Map<String, FieldSource> getFieldSources() {
        return fieldSources;
    }

    public void setFieldSources(Map<String, FieldSource> fieldSources) {
        this.fieldSources = fieldSources;
    }

    /** The provenance of {@code field}, or null. Rows loaded before provenance was recorded have none. */
    public FieldSource getFieldSource(String field) {
        return fieldSources == null ? null : fieldSources.get(field);
    }

    /**
     * Records the provenance of {@code field}. Replaces the map rather than mutating it, so a row
     * loaded with a null column, or a map shared with another quarter, is never edited in place.
     */
    public void putFieldSource(String field, FieldSource source) {
        Map<String, FieldSource> updated = fieldSources == null ? new HashMap<>() : new HashMap<>(fieldSources);
        updated.put(field, source);
        fieldSources = updated;
    }
}
