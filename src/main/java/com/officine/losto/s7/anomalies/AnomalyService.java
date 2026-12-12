package com.officine.losto.s7.anomalies;

import com.officine.losto.config.AnomalyProperties;
import com.officine.losto.entity.MouvementStock;
import com.officine.losto.entity.Sell;
import com.officine.losto.model.SellDetailsRepo;
import com.officine.losto.model.SellRepo;
import com.officine.losto.s7.anomalies.AnomalyDetector.Adjustment;
import com.officine.losto.s7.anomalies.AnomalyDetector.Ticket;
import com.officine.losto.s7.stocks.domain.TypeMouvementStock;
import com.officine.losto.s7.stocks.repository.MouvementStockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Charge les ventes et mouvements puis délègue la détection à {@link AnomalyDetector}. */
@Service
public class AnomalyService {

	static final int MAX_DAYS = 90;

	private final SellRepo sellRepo;
	private final SellDetailsRepo sellDetailsRepo;
	private final MouvementStockRepository mouvementRepo;
	private final AnomalyProperties props;

	public AnomalyService(
			SellRepo sellRepo,
			SellDetailsRepo sellDetailsRepo,
			MouvementStockRepository mouvementRepo,
			AnomalyProperties props) {
		this.sellRepo = sellRepo;
		this.sellDetailsRepo = sellDetailsRepo;
		this.mouvementRepo = mouvementRepo;
		this.props = props;
	}

	@Transactional(readOnly = true)
	public List<Anomaly> detect(Integer days) {
		int window = Math.max(7, Math.min(MAX_DAYS, days == null ? props.windowDays() : days));
		return detect(LocalDate.now(), window);
	}

	List<Anomaly> detect(LocalDate today, int window) {
		LocalDate from = today.minusDays(window - 1L);
		LocalDate historyFrom = from.minusDays(props.baselineDays());

		Map<Long, double[]> agg = new HashMap<>(); // sellId -> [linesTotal, gross, discount, lines, maxDiscount]
		for (Object[] r : sellDetailsRepo.linesBetween(historyFrom, today)) {
			long id = ((Number) r[0]).longValue();
			double qty = r[1] == null ? 0 : ((Number) r[1]).doubleValue();
			double price = r[2] == null ? 0 : ((Number) r[2]).doubleValue();
			double disc = r[3] == null ? 0 : ((Number) r[3]).doubleValue();
			double[] a = agg.computeIfAbsent(id, k -> new double[5]);
			double gross = qty * price;
			a[0] += gross * (100 - disc) / 100;
			a[1] += gross;
			a[2] += gross * disc / 100;
			a[3] += 1;
			a[4] = Math.max(a[4], disc);
		}

		List<Ticket> tickets = new ArrayList<>();
		for (Sell s : sellRepo.findBetween(historyFrom, today)) {
			double[] a = agg.get(s.getId());
			tickets.add(new Ticket(
					s.getId(), s.getNumber(), s.getDateVente(), s.getSeller(),
					s.getPointDeVente() == null ? null : s.getPointDeVente().getId(),
					s.getPointDeVente() == null ? null : s.getPointDeVente().getLibelle(),
					s.getTotalPrice(), s.getAmountReceived(), s.getChangeGiven(), s.getPaymentMode(),
					a == null ? null : money(a[0]), a == null ? BigDecimal.ZERO : money(a[1]),
					a == null ? BigDecimal.ZERO : money(a[2]), a == null ? 0 : (int) a[3], a == null ? 0 : (int) a[4]));
		}

		List<Adjustment> adjustments = new ArrayList<>();
		for (MouvementStock m : mouvementRepo.findAdjustmentsSince(
				Set.of(TypeMouvementStock.AJUSTEMENT_INVENTAIRE, TypeMouvementStock.CORRECTION),
				from.atStartOfDay())) {
			String name = m.getProduct().getName();
			adjustments.add(new Adjustment(
					m.getId(), m.getDateMouvement().toLocalDate(), m.getProduct().getId(),
					name != null && !name.isBlank() ? name : String.valueOf(m.getProduct().getId()),
					m.getQuantiteAlgebrique(), m.getCostPrice(),
					m.getAppUser() == null ? null : m.getAppUser().getName(),
					m.getPointDeVente() == null ? null : m.getPointDeVente().getLibelle()));
		}
		return AnomalyDetector.detect(tickets, adjustments, from, props.toThresholds());
	}

	private static BigDecimal money(double v) {
		return BigDecimal.valueOf(v).setScale(2, java.math.RoundingMode.HALF_UP);
	}
}
