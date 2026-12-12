package com.officine.losto.config;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class AnomalyPropertiesTest {

	@Test
	void defaultsMatchTheDocumentedValues() {
		var t = AnomalyProperties.defaults().toThresholds();
		assertThat(t.largeDiscountPct()).isEqualTo(30);
		assertThat(t.veryLargeDiscountPct()).isEqualTo(50);
		assertThat(t.robustZ()).isEqualTo(3.5);
		assertThat(t.highAmount()).isEqualByComparingTo("1000");
		assertThat(t.inventoryValue()).isEqualByComparingTo("50000");
		assertThat(t.sellerDiscountMargin()).isEqualTo(0.05);
		assertThat(AnomalyProperties.defaults().windowDays()).isEqualTo(30);
		assertThat(AnomalyProperties.defaults().baselineDays()).isEqualTo(90);
	}

	@Test
	void invalidValuesFallBackToDefaults() {
		var p = new AnomalyProperties(-5, 0, -1, 0, -2, -1, 0, new BigDecimal("-3"), new BigDecimal("-1"),
				new BigDecimal("-1"), -4, 0, 0, -0.1, 0, 0, 0, 0, BigDecimal.ZERO, 0, 0);
		assertThat(p.windowDays()).isEqualTo(30);
		assertThat(p.largeDiscountPct()).isEqualTo(30);
		assertThat(p.robustZ()).isEqualTo(3.5);
		assertThat(p.highAmount()).isEqualByComparingTo("1000");
		assertThat(p.moneyTolerance()).isEqualByComparingTo("0.5");
		assertThat(p.inventoryValue()).isEqualByComparingTo("50000");
		assertThat(p.repeatedLossCount()).isEqualTo(3);
	}

	@Test
	void theHighDiscountThresholdIsNeverBelowTheAlertThreshold() {
		var p = new AnomalyProperties(30, 90, 40, 20, 3.5, 14, 20, null, null, null, 5, 3, 3, 0.1, 3, 2, 5, 10, null, 5, 3);
		assertThat(p.largeDiscountPct()).isEqualTo(40);
		assertThat(p.veryLargeDiscountPct()).isEqualTo(40);
	}

	@Test
	void customThresholdsAreCarriedToTheDetector() {
		var p = new AnomalyProperties(7, 60, 20, 40, 4, 10, 5, new BigDecimal("500"), new BigDecimal("1"),
				new BigDecimal("2"), 4, 2, 2, 0.2, 2.5, 1.5, 8, 5, new BigDecimal("1000"), 3, 2);
		var t = p.toThresholds();
		assertThat(t.largeDiscountPct()).isEqualTo(20);
		assertThat(t.highAmount()).isEqualByComparingTo("500");
		assertThat(t.sellerDiscountMargin()).isEqualTo(0.08);
		assertThat(t.multipleRefundsPerDay()).isEqualTo(2);
		assertThat(t.repeatedLossCount()).isEqualTo(2);
		assertThat(t.inventoryHugeMultiple()).isEqualTo(3);
	}
}
