package com.officine.losto.s5.reappro.suggest;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReorderCalculatorTest {

	private static final ReorderCalculator.Params P = new ReorderCalculator.Params(7, 14, 1.65);

	private static int[] constant(int days, int perDay) {
		int[] a = new int[days];
		Arrays.fill(a, perDay);
		return a;
	}

	@Test
	void noSalesMeansNothingToOrder() {
		var r = ReorderCalculator.compute(new int[90], 0, P);
		assertThat(r.urgency()).isEqualTo(ReorderCalculator.Urgency.OK);
		assertThat(r.suggestedQty()).isZero();
		assertThat(r.daysOfCover()).isNull();
	}

	@Test
	void emptyHistoryIsOk() {
		assertThat(ReorderCalculator.compute(new int[0], 5, P).urgency()).isEqualTo(ReorderCalculator.Urgency.OK);
	}

	@Test
	void constantDemandHasNoSafetyStock() {
		// 10/jour, σ = 0 : ROP = 70, cible = 10 × 21 = 210.
		var r = ReorderCalculator.compute(constant(90, 10), 50, P);
		assertThat(r.avgDailySales()).isEqualTo(10.0);
		assertThat(r.safetyStock()).isZero();
		assertThat(r.reorderPoint()).isEqualTo(70);
		assertThat(r.suggestedQty()).isEqualTo(160);
		assertThat(r.urgency()).isEqualTo(ReorderCalculator.Urgency.HIGH); // 5 j de couverture < 7 j de délai
	}

	@Test
	void stockoutIsCritical() {
		var r = ReorderCalculator.compute(constant(90, 4), 0, P);
		assertThat(r.urgency()).isEqualTo(ReorderCalculator.Urgency.CRITICAL);
		assertThat(r.suggestedQty()).isEqualTo(84);
	}

	@Test
	void stockAboveReorderPointNeedsNothing() {
		var r = ReorderCalculator.compute(constant(90, 10), 71, P);
		assertThat(r.urgency()).isEqualTo(ReorderCalculator.Urgency.OK);
		assertThat(r.suggestedQty()).isZero();
	}

	@Test
	void coverBetweenLeadTimeAndReorderPointIsNormal() {
		// ROP = 70 + sécurité ; avec σ = 0 il n'existe pas de zone « normal » : on la crée par la variabilité.
		int[] a = new int[90];
		for (int i = 0; i < a.length; i++) {
			a[i] = i % 2 == 0 ? 0 : 20; // μ = 10, σ ≈ 10
		}
		var r = ReorderCalculator.compute(a, 85, P);
		assertThat(r.safetyStock()).isPositive();
		assertThat(r.urgency()).isEqualTo(ReorderCalculator.Urgency.NORMAL);
		assertThat(r.suggestedQty()).isPositive();
	}

	@Test
	void recentTrendWeighsMore() {
		int[] a = new int[90];
		Arrays.fill(a, 0, 62, 2);
		Arrays.fill(a, 62, 90, 10); // la demande a explosé ces 28 derniers jours
		var r = ReorderCalculator.compute(a, 0, P);
		double flat = (62 * 2 + 28 * 10) / 90.0;
		assertThat(r.avgDailySales()).isGreaterThan(flat);
	}

	@Test
	void negativeStockIsTreatedAsZero() {
		assertThat(ReorderCalculator.compute(constant(30, 3), -5, P).urgency())
				.isEqualTo(ReorderCalculator.Urgency.CRITICAL);
	}

	@Test
	void rejectsNegativeParams() {
		assertThatThrownBy(() -> new ReorderCalculator.Params(-1, 0, 1)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void pendingStockReducesOrCancelsTheSuggestion() {
		// 10/jour : ROP = 70, cible = 210.
		var partial = ReorderCalculator.compute(constant(90, 10), 20, 30, P); // position 50 ≤ 70
		assertThat(partial.suggestedQty()).isEqualTo(160);
		var covered = ReorderCalculator.compute(constant(90, 10), 20, 100, P); // position 120 > 70
		assertThat(covered.urgency()).isEqualTo(ReorderCalculator.Urgency.OK);
		assertThat(covered.suggestedQty()).isZero();
	}

	@Test
	void seasonalFactorScalesDemandAndTheSuggestion() {
		// 10/jour ; avec ×1,5 la demande attendue est 15/jour : ROP = 105, cible = 15 × 21 = 315
		var base = ReorderCalculator.compute(constant(90, 10), 80, 0, P);
		assertThat(base.urgency()).isEqualTo(ReorderCalculator.Urgency.OK); // 80 > 70
		var season = ReorderCalculator.compute(constant(90, 10), 80, 0, P, 1.5);
		assertThat(season.avgDailySales()).isEqualTo(15.0);
		assertThat(season.reorderPoint()).isEqualTo(105);
		assertThat(season.suggestedQty()).isEqualTo(235);
		assertThat(season.seasonalFactor()).isEqualTo(1.5);
	}

	@Test
	void aFactorBelowOneReducesTheNeed() {
		var r = ReorderCalculator.compute(constant(90, 10), 60, 0, P, 0.5); // ROP 35 < 60
		assertThat(r.urgency()).isEqualTo(ReorderCalculator.Urgency.OK);
	}

	@Test
	void nullOrNeutralFactorChangesNothing() {
		var a = ReorderCalculator.compute(constant(90, 10), 50, 0, P);
		var b = ReorderCalculator.compute(constant(90, 10), 50, 0, P, 1.0);
		assertThat(b.suggestedQty()).isEqualTo(a.suggestedQty());
		assertThat(a.seasonalFactor()).isNull();
	}
}
