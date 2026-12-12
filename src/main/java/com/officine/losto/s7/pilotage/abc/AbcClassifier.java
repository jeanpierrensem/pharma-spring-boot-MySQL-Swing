package com.officine.losto.s7.pilotage.abc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Classification ABC (Pareto) : les produits sont triés par valeur décroissante (CA ou marge) ;
 * la classe est fixée par la part cumulée de valeur AVANT le produit : tant qu'on n'a pas atteint
 * le seuil A (80 % par défaut) le produit est en A, puis en B jusqu'au seuil B (95 %), sinon en C.
 * Le produit qui franchit un seuil reste donc dans la classe supérieure, et il y a toujours au
 * moins un produit A. Les produits sans valeur positive sont en C.
 */
public final class AbcClassifier {

	private AbcClassifier() {
	}

	public enum Criterion {
		CA, MARGE
	}

	/** @param cost coût total des quantités vendues (0 si inconnu) */
	public record Input(long productId, String label, BigDecimal revenue, BigDecimal cost, long quantity) {
	}

	public record Line(
			int rank, long productId, String label, BigDecimal revenue, BigDecimal margin, long quantity,
			BigDecimal value, double share, double cumulativeShare, String abcClass, boolean costKnown) {
	}

	public record ClassSummary(String abcClass, int products, double productShare, BigDecimal value, double valueShare) {
	}

	public record Result(Criterion criterion, BigDecimal total, List<Line> lines, List<ClassSummary> summary) {
	}

	/**
	 * @param thresholdA part cumulée (en %) jusqu'à laquelle on est en A, strictement entre 0 et {@code thresholdB}
	 * @param thresholdB part cumulée (en %) jusqu'à laquelle on est en B, au plus 100
	 */
	public static Result classify(List<Input> inputs, Criterion criterion, double thresholdA, double thresholdB) {
		if (!(thresholdA > 0 && thresholdA < thresholdB && thresholdB <= 100)) {
			throw new IllegalArgumentException("Seuils invalides : il faut 0 < A < B <= 100");
		}
		record Row(Input in, BigDecimal revenue, BigDecimal margin, BigDecimal value) {
		}
		List<Row> rows = new ArrayList<>();
		for (Input in : inputs) {
			BigDecimal revenue = nz(in.revenue());
			BigDecimal margin = revenue.subtract(nz(in.cost()));
			rows.add(new Row(in, revenue, margin, criterion == Criterion.MARGE ? margin : revenue));
		}
		rows.sort(Comparator.comparing(Row::value, Comparator.reverseOrder())
				.thenComparing(r -> r.in().label() == null ? "" : r.in().label(), String.CASE_INSENSITIVE_ORDER)
				.thenComparingLong(r -> r.in().productId()));

		BigDecimal total = BigDecimal.ZERO;
		for (Row r : rows) {
			if (r.value().signum() > 0) {
				total = total.add(r.value());
			}
		}

		List<Line> lines = new ArrayList<>();
		BigDecimal cumulative = BigDecimal.ZERO;
		int rank = 1;
		for (Row r : rows) {
			boolean positive = r.value().signum() > 0 && total.signum() > 0;
			double before = total.signum() > 0 ? pct(cumulative, total) : 100;
			String cls;
			double share = 0;
			if (!positive) {
				cls = "C";
			} else {
				cls = before < thresholdA ? "A" : before < thresholdB ? "B" : "C";
				share = pct(r.value(), total);
				cumulative = cumulative.add(r.value());
			}
			double cumShare = total.signum() > 0 ? pct(cumulative, total) : 0;
			lines.add(new Line(rank++, r.in().productId(), r.in().label(), scale(r.revenue()), scale(r.margin()),
					r.in().quantity(), scale(r.value()), round2(share), round2(cumShare), cls,
					nz(r.in().cost()).signum() > 0));
		}
		return new Result(criterion, scale(total), lines, summarize(lines, total));
	}

	private static List<ClassSummary> summarize(List<Line> lines, BigDecimal total) {
		List<ClassSummary> out = new ArrayList<>();
		for (String c : List.of("A", "B", "C")) {
			int n = 0;
			BigDecimal value = BigDecimal.ZERO;
			for (Line l : lines) {
				if (l.abcClass().equals(c)) {
					n++;
					if (l.value().signum() > 0) {
						value = value.add(l.value());
					}
				}
			}
			double productShare = lines.isEmpty() ? 0 : 100.0 * n / lines.size();
			double valueShare = total.signum() > 0 ? pct(value, total) : 0;
			out.add(new ClassSummary(c, n, round2(productShare), scale(value), round2(valueShare)));
		}
		return out;
	}

	private static double pct(BigDecimal part, BigDecimal total) {
		return part.multiply(BigDecimal.valueOf(100)).divide(total, 6, RoundingMode.HALF_UP).doubleValue();
	}

	private static double round2(double v) {
		return Math.round(v * 100.0) / 100.0;
	}

	private static BigDecimal scale(BigDecimal v) {
		return v.setScale(2, RoundingMode.HALF_UP);
	}

	private static BigDecimal nz(BigDecimal v) {
		return v == null ? BigDecimal.ZERO : v;
	}
}
