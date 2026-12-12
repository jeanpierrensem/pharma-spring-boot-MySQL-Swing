package com.officine.losto.s7.pilotage.abc;

import com.officine.losto.s7.pilotage.abc.AbcClassifier.Criterion;
import com.officine.losto.s7.pilotage.abc.AbcClassifier.Input;
import com.officine.losto.s7.pilotage.repository.PilotageVenteQueryRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
public class AbcService {

	private final PilotageVenteQueryRepository repo;
	private final double defaultThresholdA;
	private final double defaultThresholdB;

	public AbcService(
			PilotageVenteQueryRepository repo,
			@Value("${officine.abc.threshold-a:80}") double defaultThresholdA,
			@Value("${officine.abc.threshold-b:95}") double defaultThresholdB) {
		this.repo = repo;
		this.defaultThresholdA = defaultThresholdA;
		this.defaultThresholdB = defaultThresholdB;
	}

	/** @param thresholdA / thresholdB seuils cumulés en % ; null = valeurs de {@code officine.abc.*} */
	@Transactional(readOnly = true)
	public AbcClassifier.Result classify(
			LocalDate from, LocalDate to, Long siteId, Criterion criterion, Double thresholdA, Double thresholdB) {
		if (from == null || to == null || from.isAfter(to)) {
			throw new IllegalArgumentException("Période invalide : la date de début doit précéder la date de fin");
		}
		double a = thresholdA == null ? defaultThresholdA : thresholdA;
		double b = thresholdB == null ? defaultThresholdB : thresholdB;
		List<Input> inputs = new ArrayList<>();
		for (Object[] r : repo.aggregateProduitsAvecCout(from, to, siteId)) {
			inputs.add(new Input(
					((Number) r[0]).longValue(),
					r[1] == null ? "" : Objects.toString(r[1]),
					toBd(r[2]),
					toBd(r[4]),
					r[3] == null ? 0 : ((Number) r[3]).longValue()));
		}
		return AbcClassifier.classify(inputs, criterion == null ? Criterion.CA : criterion, a, b);
	}

	private static BigDecimal toBd(Object o) {
		if (o == null) {
			return BigDecimal.ZERO;
		}
		return o instanceof BigDecimal bd ? bd : new BigDecimal(o.toString());
	}
}
