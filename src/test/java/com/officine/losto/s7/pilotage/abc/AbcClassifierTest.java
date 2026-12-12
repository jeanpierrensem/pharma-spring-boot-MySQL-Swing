package com.officine.losto.s7.pilotage.abc;

import com.officine.losto.s7.pilotage.abc.AbcClassifier.Criterion;
import com.officine.losto.s7.pilotage.abc.AbcClassifier.Input;
import com.officine.losto.s7.pilotage.abc.AbcClassifier.Line;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AbcClassifierTest {

	private static Input p(long id, String label, String revenue, String cost) {
		return new Input(id, label, new BigDecimal(revenue), new BigDecimal(cost), 1);
	}

	private static List<String> classes(AbcClassifier.Result r) {
		return r.lines().stream().map(Line::abcClass).toList();
	}

	@Test
	void classicParetoSplit() {
		// 50 + 30 = 80 % ; 10 + 5 = 95 % ; le reste en C
		var r = AbcClassifier.classify(List.of(
				p(1, "A1", "500", "0"), p(2, "A2", "300", "0"), p(3, "B1", "100", "0"),
				p(4, "B2", "50", "0"), p(5, "C1", "30", "0"), p(6, "C2", "20", "0")),
				Criterion.CA, 80, 95);
		assertThat(classes(r)).containsExactly("A", "A", "B", "B", "C", "C");
		assertThat(r.total()).isEqualByComparingTo("1000");
		assertThat(r.lines().get(1).cumulativeShare()).isEqualTo(80.0);
	}

	@Test
	void theProductCrossingAThresholdStaysInTheHigherClass() {
		// 70 % puis 30 % : le premier (avant = 0) est A, le second (avant = 70 < 80) est A aussi
		var r = AbcClassifier.classify(List.of(p(1, "x", "70", "0"), p(2, "y", "30", "0")), Criterion.CA, 80, 95);
		assertThat(classes(r)).containsExactly("A", "A");
	}

	@Test
	void aSingleProductIsAlwaysA() {
		var r = AbcClassifier.classify(List.of(p(1, "seul", "10", "0")), Criterion.CA, 80, 95);
		assertThat(classes(r)).containsExactly("A");
		assertThat(r.lines().get(0).share()).isEqualTo(100.0);
	}

	@Test
	void marginCriterionCanReorderProducts() {
		// X : gros CA, faible marge ; Y : petit CA, grosse marge
		var in = List.of(p(1, "X", "1000", "950"), p(2, "Y", "300", "100"));
		assertThat(AbcClassifier.classify(in, Criterion.CA, 80, 95).lines().get(0).label()).isEqualTo("X");
		var byMargin = AbcClassifier.classify(in, Criterion.MARGE, 80, 95);
		assertThat(byMargin.lines().get(0).label()).isEqualTo("Y");
		assertThat(byMargin.lines().get(0).value()).isEqualByComparingTo("200");
		assertThat(byMargin.total()).isEqualByComparingTo("250");
	}

	@Test
	void productsWithoutPositiveValueAreClassC() {
		var r = AbcClassifier.classify(List.of(p(1, "gain", "100", "0"), p(2, "perte", "50", "80"), p(3, "nul", "0", "0")),
				Criterion.MARGE, 80, 95);
		assertThat(r.lines().get(0).abcClass()).isEqualTo("A");
		assertThat(r.lines().subList(1, 3)).allMatch(l -> l.abcClass().equals("C") && l.share() == 0);
		assertThat(r.total()).isEqualByComparingTo("100"); // la marge négative ne diminue pas le total
	}

	@Test
	void flagsProductsWhoseCostIsUnknown() {
		var r = AbcClassifier.classify(List.of(p(1, "avec", "100", "40"), p(2, "sans", "50", "0")), Criterion.MARGE, 80, 95);
		assertThat(r.lines()).filteredOn(l -> l.label().equals("avec")).allMatch(Line::costKnown);
		assertThat(r.lines()).filteredOn(l -> l.label().equals("sans")).noneMatch(Line::costKnown);
	}

	@Test
	void summarisesEachClass() {
		var r = AbcClassifier.classify(List.of(
				p(1, "A1", "800", "0"), p(2, "B1", "150", "0"), p(3, "C1", "30", "0"), p(4, "C2", "20", "0")),
				Criterion.CA, 80, 95);
		var a = r.summary().get(0);
		assertThat(a.abcClass()).isEqualTo("A");
		assertThat(a.products()).isEqualTo(1);
		assertThat(a.productShare()).isEqualTo(25.0);
		assertThat(a.valueShare()).isEqualTo(80.0);
		assertThat(r.summary().get(2).products()).isEqualTo(2);
		assertThat(r.summary().stream().mapToDouble(AbcClassifier.ClassSummary::valueShare).sum()).isEqualTo(100.0);
	}

	@Test
	void emptyInputGivesAnEmptyResult() {
		var r = AbcClassifier.classify(List.of(), Criterion.CA, 80, 95);
		assertThat(r.lines()).isEmpty();
		assertThat(r.total()).isEqualByComparingTo("0");
		assertThat(r.summary()).hasSize(3);
	}

	@Test
	void ranksAreConsecutiveAndTiesAreStable() {
		var r = AbcClassifier.classify(List.of(p(2, "b", "10", "0"), p(1, "a", "10", "0")), Criterion.CA, 80, 95);
		assertThat(r.lines()).extracting(Line::rank).containsExactly(1, 2);
		assertThat(r.lines()).extracting(Line::label).containsExactly("a", "b");
	}

	@Test
	void rejectsInconsistentThresholds() {
		assertThatThrownBy(() -> AbcClassifier.classify(List.of(), Criterion.CA, 95, 80))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AbcClassifier.classify(List.of(), Criterion.CA, 0, 90))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> AbcClassifier.classify(List.of(), Criterion.CA, 80, 101))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
