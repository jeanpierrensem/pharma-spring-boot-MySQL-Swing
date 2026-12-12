package com.officine.losto.config;

import com.officine.losto.s7.anomalies.AnomalyDetector;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.math.BigDecimal;

/**
 * Seuils de détection d'anomalies ({@code officine.anomalies.*}). Une valeur absente ou invalide
 * retombe sur sa valeur par défaut, pour qu'une faute de frappe ne désactive pas silencieusement un contrôle.
 *
 * @param windowDays              période contrôlée par défaut (jours)
 * @param baselineDays            historique antérieur servant de référence (jours)
 * @param largeDiscountPct        remise de ligne (%) à partir de laquelle on alerte
 * @param veryLargeDiscountPct    remise de ligne (%) à partir de laquelle l'alerte est de gravité élevée
 * @param robustZ                 écart (en écarts-types robustes) au-delà duquel une recette journalière est inhabituelle
 * @param minDaysForDaily         jours d'historique minimum pour juger la recette d'un point de vente
 * @param minTicketsPerSeller     tickets minimum avant de comparer un vendeur aux autres
 * @param highAmount              écart de caisse (monnaie) à partir duquel la gravité est élevée
 * @param moneyTolerance          tolérance sur la monnaie rendue
 * @param totalTolerance          tolérance entre le total du ticket et la somme de ses lignes
 * @param largeRefundMultiple     remboursement alerté à partir de N fois le ticket médian
 * @param multipleRefundsPerDay   remboursements d'un même vendeur dans la journée à partir desquels on alerte
 * @param sellerRefundMinCount    remboursements minimum d'un vendeur avant d'évaluer son taux
 * @param sellerRefundMinRate     taux de remboursement minimum (0,10 = 10 %) pour alerter un vendeur
 * @param sellerRefundMultiple    taux d'un vendeur au moins N fois celui des autres
 * @param sellerDiscountMultiple  taux de remise d'un vendeur au moins N fois celui des autres
 * @param sellerDiscountMarginPts écart minimum en points de pourcentage avec les autres vendeurs
 * @param inventoryMinQty         quantité d'un ajustement d'inventaire à partir de laquelle on alerte
 * @param inventoryValue          valeur (prix de revient) d'un ajustement à partir de laquelle on alerte
 * @param inventoryHugeMultiple   au-delà de N fois ces seuils, la gravité est élevée
 * @param repeatedLossCount       pertes sur un même produit à partir desquelles on alerte
 */
@ConfigurationProperties(prefix = "officine.anomalies")
public record AnomalyProperties(
		@DefaultValue("30") int windowDays,
		@DefaultValue("90") int baselineDays,
		@DefaultValue("30") int largeDiscountPct,
		@DefaultValue("50") int veryLargeDiscountPct,
		@DefaultValue("3.5") double robustZ,
		@DefaultValue("14") int minDaysForDaily,
		@DefaultValue("20") int minTicketsPerSeller,
		@DefaultValue("1000") BigDecimal highAmount,
		@DefaultValue("0.5") BigDecimal moneyTolerance,
		@DefaultValue("1") BigDecimal totalTolerance,
		@DefaultValue("5") double largeRefundMultiple,
		@DefaultValue("3") int multipleRefundsPerDay,
		@DefaultValue("3") int sellerRefundMinCount,
		@DefaultValue("0.10") double sellerRefundMinRate,
		@DefaultValue("3") double sellerRefundMultiple,
		@DefaultValue("2") double sellerDiscountMultiple,
		@DefaultValue("5") double sellerDiscountMarginPts,
		@DefaultValue("10") int inventoryMinQty,
		@DefaultValue("50000") BigDecimal inventoryValue,
		@DefaultValue("5") int inventoryHugeMultiple,
		@DefaultValue("3") int repeatedLossCount) {

	public AnomalyProperties {
		windowDays = positive(windowDays, 30);
		baselineDays = positive(baselineDays, 90);
		largeDiscountPct = positive(largeDiscountPct, 30);
		veryLargeDiscountPct = Math.max(positive(veryLargeDiscountPct, 50), largeDiscountPct);
		robustZ = robustZ > 0 ? robustZ : 3.5;
		minDaysForDaily = positive(minDaysForDaily, 14);
		minTicketsPerSeller = positive(minTicketsPerSeller, 20);
		highAmount = positive(highAmount, "1000");
		moneyTolerance = moneyTolerance == null || moneyTolerance.signum() < 0 ? new BigDecimal("0.5") : moneyTolerance;
		totalTolerance = totalTolerance == null || totalTolerance.signum() < 0 ? BigDecimal.ONE : totalTolerance;
		largeRefundMultiple = largeRefundMultiple > 0 ? largeRefundMultiple : 5;
		multipleRefundsPerDay = positive(multipleRefundsPerDay, 3);
		sellerRefundMinCount = positive(sellerRefundMinCount, 3);
		sellerRefundMinRate = sellerRefundMinRate > 0 ? sellerRefundMinRate : 0.10;
		sellerRefundMultiple = sellerRefundMultiple > 0 ? sellerRefundMultiple : 3;
		sellerDiscountMultiple = sellerDiscountMultiple > 0 ? sellerDiscountMultiple : 2;
		sellerDiscountMarginPts = sellerDiscountMarginPts > 0 ? sellerDiscountMarginPts : 5;
		inventoryMinQty = positive(inventoryMinQty, 10);
		inventoryValue = positive(inventoryValue, "50000");
		inventoryHugeMultiple = positive(inventoryHugeMultiple, 5);
		repeatedLossCount = positive(repeatedLossCount, 3);
	}

	/** Valeurs par défaut (tests, usage hors Spring). */
	public static AnomalyProperties defaults() {
		return new AnomalyProperties(0, 0, 0, 0, 0, 0, 0, null, null, null, 0, 0, 0, 0, 0, 0, 0, 0, null, 0, 0);
	}

	public AnomalyDetector.Thresholds toThresholds() {
		return new AnomalyDetector.Thresholds(
				largeDiscountPct, veryLargeDiscountPct, robustZ, minDaysForDaily, minTicketsPerSeller,
				highAmount, moneyTolerance, totalTolerance, largeRefundMultiple, multipleRefundsPerDay,
				sellerRefundMinCount, sellerRefundMinRate, sellerRefundMultiple, sellerDiscountMultiple,
				sellerDiscountMarginPts / 100.0, inventoryMinQty, inventoryValue, inventoryHugeMultiple,
				repeatedLossCount);
	}

	private static int positive(int v, int fallback) {
		return v > 0 ? v : fallback;
	}

	private static BigDecimal positive(BigDecimal v, String fallback) {
		return v != null && v.signum() > 0 ? v : new BigDecimal(fallback);
	}
}
