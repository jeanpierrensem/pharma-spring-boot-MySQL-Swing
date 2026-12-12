package com.officine.losto.s7.pilotage.abc;

import com.officine.losto.s7.pilotage.abc.AbcClassifier.Criterion;
import com.officine.losto.s7.pilotage.repository.PilotageVenteQueryRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AbcServiceTest {

	private static final LocalDate FROM = LocalDate.of(2026, 11, 1);
	private static final LocalDate TO = LocalDate.of(2026, 11, 30);

	private final PilotageVenteQueryRepository repo = mock(PilotageVenteQueryRepository.class);
	private final AbcService service = new AbcService(repo, 80, 95);

	private void rows() {
		when(repo.aggregateProduitsAvecCout(eq(FROM), eq(TO), any())).thenReturn(List.<Object[]>of(
				new Object[] {1L, "Doliprane", new BigDecimal("900"), 30L, new BigDecimal("600")},
				new Object[] {2L, "Vitamine C", new BigDecimal("100"), 10L, new BigDecimal("10")}));
	}

	@Test
	void usesTheConfiguredThresholdsByDefault() {
		rows();
		var r = service.classify(FROM, TO, null, null, null, null);
		assertThat(r.criterion()).isEqualTo(Criterion.CA);
		assertThat(r.lines()).extracting(AbcClassifier.Line::abcClass).containsExactly("A", "B"); // 90 % ≥ 80 %
	}

	@Test
	void requestThresholdsOverrideTheDefaults() {
		rows();
		var r = service.classify(FROM, TO, null, Criterion.CA, 50.0, 60.0);
		assertThat(r.lines()).extracting(AbcClassifier.Line::abcClass).containsExactly("A", "C");
	}

	@Test
	void classifiesOnMargin() {
		rows();
		var r = service.classify(FROM, TO, null, Criterion.MARGE, null, null);
		// marges : Doliprane 300, Vitamine C 90
		assertThat(r.lines().get(0).label()).isEqualTo("Doliprane");
		assertThat(r.lines().get(0).margin()).isEqualByComparingTo("300");
		assertThat(r.total()).isEqualByComparingTo("390");
	}

	@Test
	void rejectsAnInvalidPeriodOrThresholds() {
		assertThatThrownBy(() -> service.classify(TO, FROM, null, Criterion.CA, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.classify(null, TO, null, Criterion.CA, null, null))
				.isInstanceOf(IllegalArgumentException.class);
		rows();
		assertThatThrownBy(() -> service.classify(FROM, TO, null, Criterion.CA, 90.0, 80.0))
				.isInstanceOf(IllegalArgumentException.class);
	}
}
