package com.officine.losto.s7.anomalies;

import com.officine.losto.s7.anomalies.Anomaly.Severity;
import com.officine.losto.s7.anomalies.Anomaly.Type;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Détection d'anomalies par règles et statistiques robustes (médiane / MAD), sans accès base.
 * Les valeurs aberrantes ne faussent donc pas elles-mêmes la référence à laquelle on les compare.
 */
public final class AnomalyDetector {

	private AnomalyDetector() {
	}

	/** Ticket de vente réduit à ce qui sert aux contrôles. */
	public record Ticket(
			long id, String number, LocalDate date, String seller, Long pdvId, String pdvLabel,
			BigDecimal total, BigDecimal received, BigDecimal change, String paymentMode,
			/** Somme recalculée des lignes (quantité × prix × (100 − remise) / 100) ; null si aucune ligne. */
			BigDecimal linesTotal,
			/** Somme brute des lignes avant remise. */
			BigDecimal gross,
			BigDecimal discountAmount,
			int lineCount,
			int maxDiscountPct) {

		boolean refund() {
			return paymentMode != null && "remboursement".equalsIgnoreCase(paymentMode.trim());
		}

		boolean paid() {
			return paymentMode != null && !paymentMode.isBlank() && !refund();
		}
	}

	/** Mouvement de stock manuel de type inventaire / correction. */
	public record Adjustment(
			long id, LocalDate date, long productId, String productLabel, int quantity,
			BigDecimal unitCost, String user, String location) {
	}

	/** Seuils de détection ; voir {@code AnomalyProperties} pour la signification de chacun. */
	public record Thresholds(
			int largeDiscountPct,
			int veryLargeDiscountPct,
			double robustZ,
			int minDaysForDaily,
			int minTicketsPerSeller,
			BigDecimal highAmount,
			BigDecimal moneyTolerance,
			BigDecimal totalTolerance,
			double largeRefundMultiple,
			int multipleRefundsPerDay,
			int sellerRefundMinCount,
			double sellerRefundMinRate,
			double sellerRefundMultiple,
			double sellerDiscountMultiple,
			/** Marge minimale de taux de remise avec les autres vendeurs, en ratio (0,05 = 5 points). */
			double sellerDiscountMargin,
			int inventoryMinQty,
			BigDecimal inventoryValue,
			int inventoryHugeMultiple,
			int repeatedLossCount) {

		public static Thresholds defaults() {
			return new Thresholds(30, 50, 3.5, 14, 20, new BigDecimal("1000"), new BigDecimal("0.5"), BigDecimal.ONE,
					5, 3, 3, 0.10, 3, 2, 0.05, 10, new BigDecimal("50000"), 5, 3);
		}
	}

	/** @param from premier jour (inclus) de la fenêtre à signaler ; l'historique antérieur ne sert que de référence */
	public static List<Anomaly> detect(
			List<Ticket> tickets, List<Adjustment> adjustments, LocalDate from, Thresholds t) {
		List<Anomaly> out = new ArrayList<>();
		List<Ticket> window = tickets.stream().filter(k -> !k.date().isBefore(from)).toList();
		out.addAll(ticketRules(window, tickets, t));
		out.addAll(dailyOutliers(tickets, from, t));
		out.addAll(sellerRates(window, t));
		out.addAll(inventory(adjustments.stream().filter(a -> !a.date().isBefore(from)).toList(), t));
		out.sort(Comparator
				.comparing((Anomaly a) -> a.severity().ordinal())
				.thenComparing(Anomaly::date, Comparator.reverseOrder())
				.thenComparing(a -> a.type().ordinal()));
		return out;
	}

	// ---------- contrôles par ticket ----------

	static List<Anomaly> ticketRules(List<Ticket> window, List<Ticket> history, Thresholds t) {
		List<Anomaly> out = new ArrayList<>();
		double medianTotal = median(history.stream().filter(k -> !k.refund() && k.total() != null)
				.map(k -> k.total().doubleValue()).toList());
		Map<String, Integer> refundsPerSellerDay = new HashMap<>();
		Map<String, Ticket> firstRefund = new HashMap<>();

		for (Ticket k : window) {
			String subject = k.pdvLabel() == null ? "-" : k.pdvLabel();
			BigDecimal total = nz(k.total());

			if (k.paid() && k.received() != null && k.received().signum() > 0) {
				BigDecimal gap = total.subtract(k.received());
				if (gap.compareTo(new BigDecimal("0.01")) > 0) {
					out.add(new Anomaly(Type.CASH_UNDERPAID, bySize(gap, t.highAmount()), k.date(), subject, k.number(),
							k.received(), total, null));
				} else if (k.change() != null) {
					BigDecimal expected = k.received().subtract(total);
					if (expected.subtract(k.change()).abs().compareTo(t.moneyTolerance()) > 0) {
						out.add(new Anomaly(Type.CASH_CHANGE_MISMATCH, bySize(expected.subtract(k.change()).abs(), t.highAmount()),
								k.date(), subject, k.number(), k.change(), expected, null));
					}
				}
			}
			if (!k.refund() && k.linesTotal() != null) {
				BigDecimal diff = total.subtract(k.linesTotal()).abs();
				if (diff.compareTo(t.totalTolerance()) > 0) {
					out.add(new Anomaly(Type.TICKET_TOTAL_MISMATCH, bySize(diff, t.highAmount()), k.date(), subject, k.number(),
							total, k.linesTotal(), null));
				}
			}
			if (k.maxDiscountPct() >= t.largeDiscountPct()) {
				out.add(new Anomaly(Type.HIGH_DISCOUNT,
						k.maxDiscountPct() >= t.veryLargeDiscountPct() ? Severity.HIGH : Severity.MEDIUM,
						k.date(), seller(k), k.number(), BigDecimal.valueOf(k.maxDiscountPct()),
						BigDecimal.valueOf(t.largeDiscountPct()), null));
			}
			if (k.refund()) {
				if (medianTotal > 0 && total.doubleValue() >= t.largeRefundMultiple() * medianTotal) {
					out.add(new Anomaly(Type.LARGE_REFUND,
							total.doubleValue() >= 2 * t.largeRefundMultiple() * medianTotal ? Severity.HIGH : Severity.MEDIUM,
							k.date(), seller(k), k.number(), total, BigDecimal.valueOf(medianTotal).setScale(2, RoundingMode.HALF_UP),
							round(total.doubleValue() / medianTotal)));
				}
				String key = seller(k) + "|" + k.date();
				refundsPerSellerDay.merge(key, 1, Integer::sum);
				firstRefund.putIfAbsent(key, k);
			}
		}
		for (Map.Entry<String, Integer> e : refundsPerSellerDay.entrySet()) {
			if (e.getValue() >= t.multipleRefundsPerDay()) {
				Ticket k = firstRefund.get(e.getKey());
				out.add(new Anomaly(Type.MULTIPLE_REFUNDS_DAY, e.getValue() >= 2 * t.multipleRefundsPerDay() ? Severity.HIGH : Severity.MEDIUM,
						k.date(), seller(k), null, BigDecimal.valueOf(e.getValue()),
						BigDecimal.valueOf(t.multipleRefundsPerDay() - 1L), null));
			}
		}
		return out;
	}

	// ---------- chiffre d'affaires journalier par point de vente ----------

	static List<Anomaly> dailyOutliers(List<Ticket> history, LocalDate from, Thresholds t) {
		Map<Long, Map<LocalDate, BigDecimal>> perPdv = new HashMap<>();
		Map<Long, String> labels = new HashMap<>();
		for (Ticket k : history) {
			if (k.refund() || k.pdvId() == null || k.total() == null) {
				continue;
			}
			perPdv.computeIfAbsent(k.pdvId(), x -> new TreeMap<>()).merge(k.date(), k.total(), BigDecimal::add);
			labels.put(k.pdvId(), k.pdvLabel());
		}
		List<Anomaly> out = new ArrayList<>();
		for (Map.Entry<Long, Map<LocalDate, BigDecimal>> e : perPdv.entrySet()) {
			Map<LocalDate, BigDecimal> days = e.getValue();
			if (days.size() < t.minDaysForDaily()) {
				continue;
			}
			List<Double> values = days.values().stream().map(BigDecimal::doubleValue).toList();
			double med = median(values);
			double scale = robustScale(values, med);
			if (scale <= 0) {
				continue;
			}
			for (Map.Entry<LocalDate, BigDecimal> d : days.entrySet()) {
				if (d.getKey().isBefore(from)) {
					continue;
				}
				double z = (d.getValue().doubleValue() - med) / scale;
				if (Math.abs(z) >= t.robustZ()) {
					out.add(new Anomaly(Type.DAILY_REVENUE_OUTLIER,
							Math.abs(z) >= 2 * t.robustZ() ? Severity.HIGH : Severity.MEDIUM,
							d.getKey(), labels.get(e.getKey()), null, d.getValue(),
							BigDecimal.valueOf(med).setScale(2, RoundingMode.HALF_UP), round(z)));
				}
			}
		}
		return out;
	}

	// ---------- taux de remise et de remboursement par vendeur ----------

	static List<Anomaly> sellerRates(List<Ticket> window, Thresholds t) {
		double globalGross = 0;
		double globalDiscount = 0;
		long globalTickets = 0;
		long globalRefunds = 0;
		for (Ticket k : window) {
			globalGross += nz(k.gross()).doubleValue();
			globalDiscount += nz(k.discountAmount()).doubleValue();
			globalTickets++;
			if (k.refund()) {
				globalRefunds++;
			}
		}
		record Acc(double gross, double discount, int lines, int tickets, int refunds, LocalDate last) {
		}
		Map<String, Acc> perSeller = new HashMap<>();
		for (Ticket k : window) {
			perSeller.merge(seller(k),
					new Acc(nz(k.gross()).doubleValue(), nz(k.discountAmount()).doubleValue(), k.lineCount(), 1,
							k.refund() ? 1 : 0, k.date()),
					(a, b) -> new Acc(a.gross + b.gross, a.discount + b.discount, a.lines + b.lines,
							a.tickets + b.tickets, a.refunds + b.refunds, a.last.isAfter(b.last) ? a.last : b.last));
		}

		List<Anomaly> out = new ArrayList<>();
		for (Map.Entry<String, Acc> e : perSeller.entrySet()) {
			Acc a = e.getValue();
			if (a.tickets < t.minTicketsPerSeller()) {
				continue;
			}
			// Référence = les autres vendeurs : un vendeur très atypique ne fausse pas sa propre comparaison.
			double othersGross = globalGross - a.gross;
			double othersDiscRate = othersGross > 0 ? (globalDiscount - a.discount) / othersGross : 0;
			double discRate = a.gross > 0 ? a.discount / a.gross : 0;
			double dm = t.sellerDiscountMultiple();
			double margin = t.sellerDiscountMargin();
			if (discRate >= Math.max(dm * othersDiscRate, othersDiscRate + margin)) {
				boolean high = discRate >= Math.max(1.5 * dm * othersDiscRate, othersDiscRate + 2 * margin);
				out.add(new Anomaly(Type.SELLER_DISCOUNT_RATE, high ? Severity.HIGH : Severity.MEDIUM, a.last,
						e.getKey(), null, pct(discRate), pct(othersDiscRate), null));
			}
			long othersTickets = globalTickets - a.tickets;
			double othersRefundRate = othersTickets > 0 ? (double) (globalRefunds - a.refunds) / othersTickets : 0;
			double refundRate = (double) a.refunds / a.tickets;
			double rm = t.sellerRefundMultiple();
			if (a.refunds >= t.sellerRefundMinCount()
					&& refundRate >= Math.max(rm * othersRefundRate, t.sellerRefundMinRate())) {
				boolean high = refundRate >= Math.max(1.5 * rm * othersRefundRate, 2 * t.sellerRefundMinRate());
				out.add(new Anomaly(Type.SELLER_REFUND_RATE, high ? Severity.HIGH : Severity.MEDIUM, a.last,
						e.getKey(), null, pct(refundRate), pct(othersRefundRate), null));
			}
		}
		return out;
	}

	// ---------- écarts d'inventaire ----------

	static List<Anomaly> inventory(List<Adjustment> adjustments, Thresholds t) {
		List<Anomaly> out = new ArrayList<>();
		Map<Long, List<Adjustment>> lossesByProduct = new HashMap<>();
		for (Adjustment a : adjustments) {
			if (a.quantity() == 0) {
				continue;
			}
			int abs = Math.abs(a.quantity());
			BigDecimal value = a.unitCost() == null ? null : a.unitCost().multiply(BigDecimal.valueOf(abs));
			boolean big = abs >= t.inventoryMinQty() || (value != null && value.compareTo(t.inventoryValue()) >= 0);
			boolean loss = a.quantity() < 0;
			if (loss) {
				lossesByProduct.computeIfAbsent(a.productId(), k -> new ArrayList<>()).add(a);
			}
			if (!big) {
				continue;
			}
			int hugeX = t.inventoryHugeMultiple();
			boolean huge = abs >= (long) hugeX * t.inventoryMinQty()
					|| (value != null && value.compareTo(t.inventoryValue().multiply(BigDecimal.valueOf(hugeX))) >= 0);
			Severity sev = huge ? Severity.HIGH : (loss ? Severity.MEDIUM : Severity.LOW);
			String subject = a.productLabel() + (a.location() == null ? "" : " — " + a.location());
			out.add(new Anomaly(loss ? Type.INVENTORY_LOSS : Type.INVENTORY_GAIN, sev, a.date(), subject,
					String.valueOf(a.id()), BigDecimal.valueOf(a.quantity()), value, null));
		}
		for (List<Adjustment> list : lossesByProduct.values()) {
			if (list.size() >= t.repeatedLossCount()) {
				Adjustment last = Collections.max(list, Comparator.comparing(Adjustment::date));
				out.add(new Anomaly(Type.REPEATED_INVENTORY_LOSS,
						list.size() >= 2 * t.repeatedLossCount() ? Severity.HIGH : Severity.MEDIUM,
						last.date(), last.productLabel(), String.valueOf(last.productId()),
						BigDecimal.valueOf(list.size()), BigDecimal.valueOf(t.repeatedLossCount() - 1L), null));
			}
		}
		return out;
	}

	// ---------- statistiques robustes ----------

	public static double median(List<Double> values) {
		if (values.isEmpty()) {
			return 0;
		}
		List<Double> s = new ArrayList<>(values);
		Collections.sort(s);
		int n = s.size();
		return n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2.0;
	}

	/** Écart-type robuste : 1,4826 × MAD ; à défaut (MAD nul) 1,2533 × écart absolu moyen. */
	public static double robustScale(List<Double> values, double median) {
		List<Double> dev = values.stream().map(v -> Math.abs(v - median)).toList();
		double mad = median(dev);
		if (mad > 0) {
			return 1.4826 * mad;
		}
		double meanAbs = dev.stream().mapToDouble(Double::doubleValue).average().orElse(0);
		return 1.2533 * meanAbs;
	}

	private static Severity bySize(BigDecimal amount, BigDecimal highFrom) {
		return amount.compareTo(highFrom) >= 0 ? Severity.HIGH : Severity.MEDIUM;
	}

	private static String seller(Ticket k) {
		return k.seller() == null || k.seller().isBlank() ? "(inconnu)" : k.seller();
	}

	private static BigDecimal nz(BigDecimal v) {
		return v == null ? BigDecimal.ZERO : v;
	}

	private static BigDecimal pct(double ratio) {
		return BigDecimal.valueOf(ratio * 100).setScale(1, RoundingMode.HALF_UP);
	}

	private static double round(double v) {
		return Math.round(v * 10.0) / 10.0;
	}
}
