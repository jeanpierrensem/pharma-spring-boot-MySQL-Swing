package com.officine.losto.s5.reappro.suggest;

import com.officine.losto.s5.reappro.suggest.SeasonalityEstimator.Config;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class SeasonalityEstimatorTest {

	private static final Config C = new Config(true, 20, 0.5, 2.0, 1.0);

	/** @param hist ventes/jour sur l'historique de l'an dernier, @param future ventes/jour sur la période à venir */
	private static int[] year(int histLen, int hist, int futureLen, int future) {
		int[] a = new int[histLen + futureLen];
		Arrays.fill(a, 0, histLen, hist);
		Arrays.fill(a, histLen, histLen + futureLen, future);
		return a;
	}

	@Test
	void ratioOfTheTwoDailyRates() {
		// 2/jour pendant l'historique, 3/jour sur la période à venir → ×1,5
		assertThat(SeasonalityEstimator.factor(year(90, 2, 21, 3), 90, 21, C)).isEqualTo(1.5);
	}

	@Test
	void aSlowerSeasonLowersTheFactor() {
		assertThat(SeasonalityEstimator.factor(year(90, 4, 21, 3), 90, 21, C)).isEqualTo(0.75);
	}

	@Test
	void theFactorIsBounded() {
		assertThat(SeasonalityEstimator.factor(year(90, 1, 21, 20), 90, 21, C)).isEqualTo(2.0);
		assertThat(SeasonalityEstimator.factor(year(90, 5, 21, 0), 90, 21, C)).isEqualTo(0.5);
	}

	@Test
	void notEnoughSalesLastYearGivesNoFactor() {
		// 90 jours × 0 unités = 0 < 20 : on ne tire aucune conclusion
		assertThat(SeasonalityEstimator.factor(year(90, 0, 21, 5), 90, 21, C)).isNull();
		int[] few = year(90, 0, 21, 0);
		few[10] = 19;
		assertThat(SeasonalityEstimator.factor(few, 90, 21, C)).isNull();
	}

	@Test
	void weightBlendsTowardsNeutral() {
		var half = new Config(true, 20, 0.5, 2.0, 0.5);
		assertThat(SeasonalityEstimator.factor(year(90, 2, 21, 4), 90, 21, half)).isEqualTo(1.5); // ×2 réduit de moitié
		var none = new Config(true, 20, 0.5, 2.0, 0.0);
		assertThat(SeasonalityEstimator.factor(year(90, 2, 21, 4), 90, 21, none)).isEqualTo(1.0);
	}

	@Test
	void disabledOrTooShortDataGivesNoFactor() {
		assertThat(SeasonalityEstimator.factor(year(90, 2, 21, 3), 90, 21, new Config(false, 20, 0.5, 2.0, 1.0))).isNull();
		assertThat(SeasonalityEstimator.factor(new int[50], 90, 21, C)).isNull();
		assertThat(SeasonalityEstimator.factor(null, 90, 21, C)).isNull();
		assertThat(SeasonalityEstimator.factor(year(90, 2, 0, 0), 90, 0, C)).isNull();
	}
}
