package com.officine.losto.s7.stocks.lots;

import com.officine.losto.s7.stocks.lots.LotBackfill.Alloc;
import com.officine.losto.s7.stocks.lots.LotBackfill.Net;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LotBackfillTest {

	private static final LocalDate D = LocalDate.of(2027, 1, 1);

	@Test
	void keepsTheNetBalanceWhenItFitsTheStock() {
		var out = LotBackfill.compute(List.of(new Net(1, D, 10), new Net(2, D.plusDays(30), 5)), 20);
		assertThat(out).containsExactlyInAnyOrder(new Alloc(1, 10), new Alloc(2, 5));
	}

	@Test
	void trimsTheExcessFromTheEarliestExpiringLotFirst() {
		// 15 en mouvements mais 9 réellement en stock : 6 de moins, retirés du lot le plus ancien.
		var out = LotBackfill.compute(List.of(new Net(2, D.plusDays(30), 5), new Net(1, D, 10)), 9);
		assertThat(out).containsExactly(new Alloc(2, 5), new Alloc(1, 4));
		assertThat(out.stream().mapToInt(Alloc::quantity).sum()).isEqualTo(9);
	}

	@Test
	void dropsLotsFullyConsumedByTheTrim() {
		var out = LotBackfill.compute(List.of(new Net(1, D, 3), new Net(2, D.plusDays(10), 10)), 8);
		assertThat(out).containsExactly(new Alloc(2, 8));
	}

	@Test
	void ignoresNonPositiveBalancesAndEmptyStock() {
		assertThat(LotBackfill.compute(List.of(new Net(1, D, 0), new Net(2, D, -4)), 10)).isEmpty();
		assertThat(LotBackfill.compute(List.of(new Net(1, D, 5)), 0)).isEmpty();
	}

	@Test
	void undatedLotsAreTrimmedLast() {
		var out = LotBackfill.compute(List.of(new Net(1, null, 5), new Net(2, D, 5)), 7);
		assertThat(out).containsExactlyInAnyOrder(new Alloc(1, 5), new Alloc(2, 2));
	}
}
