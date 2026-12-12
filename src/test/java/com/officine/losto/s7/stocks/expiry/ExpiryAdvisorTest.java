package com.officine.losto.s7.stocks.expiry;

import com.officine.losto.s7.stocks.expiry.ExpiryAdvisor.Action;
import com.officine.losto.s7.stocks.expiry.ExpiryAdvisor.Lot;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExpiryAdvisorTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

	private static Lot lot(long id, int inDays, int qty, boolean provider) {
		return new Lot(id, TODAY.plusDays(inDays), qty, provider);
	}

	@Test
	void expiredLotMustBeWithdrawn() {
		var a = ExpiryAdvisor.advise(List.of(lot(1, -3, 20, true)), 5, TODAY, 30).get(0);
		assertThat(a.action()).isEqualTo(Action.WITHDRAW);
		assertThat(a.atRiskQty()).isEqualTo(20);
		assertThat(a.daysLeft()).isEqualTo(-3);
	}

	@Test
	void lotThatSellsInTimeJustNeedsFefo() {
		// 2/jour × 60 j = 120 ≥ 50
		var a = ExpiryAdvisor.advise(List.of(lot(1, 60, 50, true)), 2, TODAY, 30).get(0);
		assertThat(a.action()).isEqualTo(Action.SELL_FIRST);
		assertThat(a.atRiskQty()).isZero();
		assertThat(a.expectedSold()).isEqualTo(50);
	}

	@Test
	void slowLotWithSupplierAndTimeIsReturned() {
		// 0,1/jour × 60 j = 6 vendus sur 50
		var a = ExpiryAdvisor.advise(List.of(lot(1, 60, 50, true)), 0.1, TODAY, 30).get(0);
		assertThat(a.expectedSold()).isEqualTo(6);
		assertThat(a.atRiskQty()).isEqualTo(44);
		assertThat(a.action()).isEqualTo(Action.RETURN);
	}

	@Test
	void slowLotTooCloseToExpiryIsPromoted() {
		var a = ExpiryAdvisor.advise(List.of(lot(1, 10, 50, true)), 0.1, TODAY, 30).get(0);
		assertThat(a.action()).isEqualTo(Action.PROMOTE);
	}

	@Test
	void slowLotWithoutSupplierIsPromoted() {
		var a = ExpiryAdvisor.advise(List.of(lot(1, 90, 50, false)), 0.1, TODAY, 30).get(0);
		assertThat(a.action()).isEqualTo(Action.PROMOTE);
	}

	@Test
	void earlierLotConsumesDemandFirst() {
		// 1/jour. Lot A (40 j, 30 u) puis lot B (60 j, 50 u).
		// A : demande 40 → vend 30, risque 0. B : demande 60 − 30 déjà sorties = 30 → vend 30, risque 20.
		var out = ExpiryAdvisor.advise(List.of(lot(2, 60, 50, false), lot(1, 40, 30, false)), 1, TODAY, 30);
		assertThat(out).extracting(ExpiryAdvisor.Advice::id).containsExactly(1L, 2L);
		assertThat(out.get(0).atRiskQty()).isZero();
		assertThat(out.get(1).expectedSold()).isEqualTo(30);
		assertThat(out.get(1).atRiskQty()).isEqualTo(20);
	}

	@Test
	void expiredLotDoesNotConsumeDemandOfOthers() {
		var out = ExpiryAdvisor.advise(List.of(lot(1, -1, 100, false), lot(2, 30, 20, false)), 1, TODAY, 30);
		assertThat(out.get(1).atRiskQty()).isZero(); // 30 jours × 1 = 30 ≥ 20
	}

	@Test
	void noSalesMeansEverythingAtRisk() {
		var a = ExpiryAdvisor.advise(List.of(lot(1, 45, 12, true)), 0, TODAY, 30).get(0);
		assertThat(a.atRiskQty()).isEqualTo(12);
		assertThat(a.action()).isEqualTo(Action.RETURN);
	}

	@Test
	void expiringTodayIsNotExpiredYet() {
		var a = ExpiryAdvisor.advise(List.of(lot(1, 0, 5, false)), 3, TODAY, 30).get(0);
		assertThat(a.daysLeft()).isZero();
		assertThat(a.action()).isEqualTo(Action.PROMOTE); // demande 0 jour restant
	}
}
