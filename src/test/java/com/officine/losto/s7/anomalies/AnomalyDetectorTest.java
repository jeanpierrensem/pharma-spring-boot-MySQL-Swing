package com.officine.losto.s7.anomalies;

import com.officine.losto.s7.anomalies.Anomaly.Severity;
import com.officine.losto.s7.anomalies.Anomaly.Type;
import com.officine.losto.s7.anomalies.AnomalyDetector.Adjustment;
import com.officine.losto.s7.anomalies.AnomalyDetector.Thresholds;
import com.officine.losto.s7.anomalies.AnomalyDetector.Ticket;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AnomalyDetectorTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
	private static final Thresholds T = Thresholds.defaults();
	private static long seq = 0;

	private static BigDecimal d(String v) {
		return new BigDecimal(v);
	}

	/** Ticket « sain » : espèces, total = lignes, aucune remise. */
	private static Ticket ok(LocalDate date, long pdv, String seller, String total) {
		return new Ticket(++seq, "T" + seq, date, seller, pdv, "PDV" + pdv, d(total), d(total), d("0"), "Espèces",
				d(total), d(total), d("0"), 1, 0);
	}

	private static Ticket with(Ticket k, String mode, String received, String change, String linesTotal, int maxDisc) {
		return new Ticket(k.id(), k.number(), k.date(), k.seller(), k.pdvId(), k.pdvLabel(), k.total(),
				received == null ? null : d(received), change == null ? null : d(change), mode,
				linesTotal == null ? null : d(linesTotal), k.gross(), k.discountAmount(), k.lineCount(), maxDisc);
	}

	private static List<Anomaly> run(List<Ticket> tickets) {
		return AnomalyDetector.detect(tickets, List.of(), TODAY.minusDays(29), T);
	}

	private static List<Type> types(List<Anomaly> a) {
		return a.stream().map(Anomaly::type).toList();
	}

	@Test
	void healthyTicketsRaiseNothing() {
		assertThat(run(List.of(ok(TODAY, 1, "A", "5000"), ok(TODAY, 1, "A", "3000")))).isEmpty();
	}

	@Test
	void flagsAnUnderpaidTicket() {
		var k = with(ok(TODAY, 1, "A", "5000"), "Espèces", "3000", "0", "5000", 0);
		var out = run(List.of(k));
		assertThat(out).hasSize(1);
		assertThat(out.get(0).type()).isEqualTo(Type.CASH_UNDERPAID);
		assertThat(out.get(0).severity()).isEqualTo(Severity.HIGH);
	}

	@Test
	void flagsWrongChange() {
		var k = with(ok(TODAY, 1, "A", "4000"), "Espèces", "5000", "500", "4000", 0); // rendu attendu : 1000
		assertThat(types(run(List.of(k)))).containsExactly(Type.CASH_CHANGE_MISMATCH);
	}

	@Test
	void acceptsCorrectChangeWithinTolerance() {
		var k = with(ok(TODAY, 1, "A", "4000"), "Espèces", "5000", "1000.2", "4000", 0);
		assertThat(run(List.of(k))).isEmpty();
	}

	@Test
	void flagsATotalThatDiffersFromItsLines() {
		var k = with(ok(TODAY, 1, "A", "4000"), "Espèces", "4000", "0", "6500", 0);
		assertThat(types(run(List.of(k)))).containsExactly(Type.TICKET_TOTAL_MISMATCH);
	}

	@Test
	void flagsLargeDiscountsBySeverity() {
		var medium = with(ok(TODAY, 1, "A", "4000"), "Espèces", "4000", "0", "4000", 35);
		var high = with(ok(TODAY, 1, "B", "4000"), "Espèces", "4000", "0", "4000", 60);
		var out = run(List.of(medium, high));
		assertThat(out).extracting(Anomaly::severity).containsExactly(Severity.HIGH, Severity.MEDIUM);
		assertThat(types(out)).containsOnly(Type.HIGH_DISCOUNT);
	}

	@Test
	void flagsARefundMuchLargerThanTheTypicalTicket() {
		List<Ticket> ts = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			ts.add(ok(TODAY.minusDays(i % 10), 1, "A", "2000"));
		}
		var refund = with(ok(TODAY, 1, "B", "25000"), "Remboursement", "0", "0", null, 0);
		ts.add(refund);
		var out = run(ts);
		assertThat(types(out)).containsExactly(Type.LARGE_REFUND);
		assertThat(out.get(0).severity()).isEqualTo(Severity.HIGH);
	}

	@Test
	void flagsManyRefundsInOneDayBySameSeller() {
		List<Ticket> ts = new ArrayList<>();
		for (int i = 0; i < 3; i++) {
			ts.add(with(ok(TODAY, 1, "B", "1000"), "Remboursement", "0", "0", null, 0));
		}
		assertThat(types(run(ts))).contains(Type.MULTIPLE_REFUNDS_DAY);
	}

	@Test
	void flagsAnUnusualDailyRevenue() {
		List<Ticket> ts = new ArrayList<>();
		for (int i = 1; i <= 40; i++) {
			ts.add(ok(TODAY.minusDays(i), 1, "A", String.valueOf(100_000 + (i % 5) * 2_000)));
		}
		ts.add(ok(TODAY, 1, "A", "10000")); // chute brutale
		var out = run(ts);
		assertThat(types(out)).containsExactly(Type.DAILY_REVENUE_OUTLIER);
		assertThat(out.get(0).score()).isNegative();
	}

	@Test
	void doesNotJudgeAPointOfSaleWithTooLittleHistory() {
		List<Ticket> ts = new ArrayList<>();
		for (int i = 1; i <= 5; i++) {
			ts.add(ok(TODAY.minusDays(i), 1, "A", "100000"));
		}
		ts.add(ok(TODAY, 1, "A", "1000"));
		assertThat(run(ts)).isEmpty();
	}

	@Test
	void flagsASellerWhoGivesFarMoreDiscountThanOthers() {
		List<Ticket> ts = new ArrayList<>();
		for (int i = 0; i < 25; i++) {
			ts.add(discounted(TODAY.minusDays(i % 20), "Normal", "1000", "20"));   // 2 %
			ts.add(discounted(TODAY.minusDays(i % 20), "Généreux", "1000", "250")); // 25 % (< seuil de 30 % par ticket)
		}
		var out = run(ts);
		assertThat(out).anyMatch(a -> a.type() == Type.SELLER_DISCOUNT_RATE && a.subject().equals("Généreux"));
		assertThat(out).noneMatch(a -> a.type() == Type.SELLER_DISCOUNT_RATE && a.subject().equals("Normal"));
	}

	private static Ticket discounted(LocalDate date, String seller, String gross, String discount) {
		BigDecimal net = d(gross).subtract(d(discount));
		return new Ticket(++seq, "T" + seq, date, seller, 1L, "PDV1", net, net, d("0"), "Espèces", net, d(gross),
				d(discount), 1, 25);
	}

	@Test
	void flagsASellerWithAnAbnormalRefundRate() {
		List<Ticket> ts = new ArrayList<>();
		for (int i = 0; i < 40; i++) {
			ts.add(ok(TODAY.minusDays(i % 20), 1, "Sérieux", "1000"));
		}
		for (int i = 0; i < 20; i++) {
			ts.add(with(ok(TODAY.minusDays(i % 20), 1, "Suspect", "1000"), i < 8 ? "Remboursement" : "Espèces",
					"1000", "0", i < 8 ? null : "1000", 0));
		}
		assertThat(run(ts)).anyMatch(a -> a.type() == Type.SELLER_REFUND_RATE && a.subject().equals("Suspect"));
	}

	@Test
	void ignoresTicketsOutsideTheWindowButUsesThemAsReference() {
		var old = with(ok(TODAY.minusDays(60), 1, "A", "5000"), "Espèces", "100", "0", "5000", 0);
		assertThat(run(List.of(old))).isEmpty();
	}

	// ---------- inventaire ----------

	private static Adjustment adj(long id, int qty, String cost) {
		return new Adjustment(id, TODAY, 1, "Paracétamol", qty, cost == null ? null : d(cost), "bob", "MC");
	}

	private static List<Anomaly> inv(Adjustment... a) {
		return AnomalyDetector.detect(List.of(), List.of(a), TODAY.minusDays(29), T);
	}

	@Test
	void flagsAnInventoryLossByQuantityOrValue() {
		assertThat(types(inv(adj(1, -12, "10")))).containsExactly(Type.INVENTORY_LOSS);
		assertThat(types(inv(adj(2, -3, "20000")))).containsExactly(Type.INVENTORY_LOSS); // 60 000 ≥ 50 000
	}

	@Test
	void smallAdjustmentsAreFine() {
		assertThat(inv(adj(1, -2, "10"), adj(2, 3, "10"))).isEmpty();
	}

	@Test
	void hugeLossIsHighAndGainIsLow() {
		assertThat(inv(adj(1, -80, "10")).get(0).severity()).isEqualTo(Severity.HIGH);
		var gain = inv(adj(2, 15, "10")).get(0);
		assertThat(gain.type()).isEqualTo(Type.INVENTORY_GAIN);
		assertThat(gain.severity()).isEqualTo(Severity.LOW);
	}

	@Test
	void flagsRepeatedLossesOnTheSameProduct() {
		var out = inv(adj(1, -2, "10"), adj(2, -3, "10"), adj(3, -1, "10"));
		assertThat(types(out)).containsExactly(Type.REPEATED_INVENTORY_LOSS);
	}

	// ---------- statistiques ----------

	@Test
	void medianAndRobustScaleIgnoreOutliers() {
		var values = List.of(10.0, 11.0, 9.0, 10.0, 12.0, 1000.0);
		double med = AnomalyDetector.median(values);
		assertThat(med).isEqualTo(10.5);
		assertThat(AnomalyDetector.robustScale(values, med)).isLessThan(5);
	}

	@Test
	void medianOfEmptyListIsZero() {
		assertThat(AnomalyDetector.median(List.of())).isZero();
	}

	@Test
	void aLowerDiscountThresholdFlagsMoreTickets() {
		var k = with(ok(TODAY, 1, "A", "4000"), "Espèces", "4000", "0", "4000", 15);
		assertThat(AnomalyDetector.detect(List.of(k), List.of(), TODAY.minusDays(29), T)).isEmpty();
		var strict = new com.officine.losto.config.AnomalyProperties(
				30, 90, 10, 50, 3.5, 14, 20, null, null, null, 5, 3, 3, 0.1, 3, 2, 5, 10, null, 5, 3).toThresholds();
		var out = AnomalyDetector.detect(List.of(k), List.of(), TODAY.minusDays(29), strict);
		assertThat(types(out)).containsExactly(Type.HIGH_DISCOUNT);
	}

	@Test
	void theRefundsPerDayThresholdIsConfigurable() {
		List<Ticket> ts = new ArrayList<>();
		for (int i = 0; i < 2; i++) {
			ts.add(with(ok(TODAY, 1, "B", "1000"), "Remboursement", "0", "0", null, 0));
		}
		assertThat(types(run(ts))).doesNotContain(Type.MULTIPLE_REFUNDS_DAY);
		var strict = new com.officine.losto.config.AnomalyProperties(
				30, 90, 30, 50, 3.5, 14, 20, null, null, null, 5, 2, 3, 0.1, 3, 2, 5, 10, null, 5, 3).toThresholds();
		assertThat(types(AnomalyDetector.detect(ts, List.of(), TODAY.minusDays(29), strict)))
				.contains(Type.MULTIPLE_REFUNDS_DAY);
	}
}
