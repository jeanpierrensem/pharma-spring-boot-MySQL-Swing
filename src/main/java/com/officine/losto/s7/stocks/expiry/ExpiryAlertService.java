package com.officine.losto.s7.stocks.expiry;

import com.officine.losto.entity.Batch;
import com.officine.losto.entity.Provider;
import com.officine.losto.entity.StockCentral;
import com.officine.losto.entity.StockPdvLot;
import com.officine.losto.model.SellDetailsRepo;
import com.officine.losto.s7.stocks.repository.StockCentralRepository;
import com.officine.losto.s7.stocks.repository.StockPdvLotRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Alertes de péremption sur le magasin central et sur les points de vente. */
@Service
public class ExpiryAlertService {

	static final int MAX_HORIZON_DAYS = 365;

	private final StockCentralRepository stockCentralRepository;
	private final StockPdvLotRepository stockPdvLotRepository;
	private final SellDetailsRepo sellDetailsRepo;
	private final int defaultHorizonDays;
	private final int returnMinDays;
	private final int historyDays;

	public ExpiryAlertService(
			StockCentralRepository stockCentralRepository,
			StockPdvLotRepository stockPdvLotRepository,
			SellDetailsRepo sellDetailsRepo,
			@Value("${officine.expiry.horizon-days:90}") int defaultHorizonDays,
			@Value("${officine.expiry.return-min-days:30}") int returnMinDays,
			@Value("${officine.expiry.history-days:90}") int historyDays) {
		this.stockCentralRepository = stockCentralRepository;
		this.stockPdvLotRepository = stockPdvLotRepository;
		this.sellDetailsRepo = sellDetailsRepo;
		this.defaultHorizonDays = defaultHorizonDays;
		this.returnMinDays = returnMinDays;
		this.historyDays = historyDays;
	}

	@Transactional(readOnly = true)
	public List<ExpiryAlertDto> alerts(Integer horizonDays) {
		int horizon = Math.max(7, Math.min(MAX_HORIZON_DAYS, horizonDays == null ? defaultHorizonDays : horizonDays));
		return alerts(LocalDate.now(), horizon);
	}

	/** Ligne de stock normalisée (magasin central ou point de vente). */
	private record Entry(
			boolean central, long locationId, String locationLabel, long productId, String productLabel,
			Batch batch, int qty, BigDecimal cost) {
		/** Groupe de simulation FEFO : tout le central ensemble, ou un point de vente. */
		String group() {
			return productId + (central ? ":C" : ":P" + locationId);
		}
	}

	List<ExpiryAlertDto> alerts(LocalDate today, int horizon) {
		LocalDate limit = today.plusDays(horizon);
		List<Entry> entries = new ArrayList<>();
		for (StockCentral s : stockCentralRepository.findExpiringUntil(limit)) {
			entries.add(new Entry(
					true, s.getMagasinCentral().getId(), s.getMagasinCentral().getLibelle(),
					s.getProduct().getId(), productLabel(s.getProduct().getName(), s.getProduct().getId()),
					s.getBatch(), nz(s.getQteDisponible()), s.getCostPrice()));
		}
		for (StockPdvLot l : stockPdvLotRepository.findExpiringUntil(limit)) {
			entries.add(new Entry(
					false, l.getPointDeVente().getId(), l.getPointDeVente().getLibelle(),
					l.getProduct().getId(), productLabel(l.getProduct().getName(), l.getProduct().getId()),
					l.getBatch(), nz(l.getQteDisponible()), null));
		}
		if (entries.isEmpty()) {
			return List.of();
		}

		LocalDate from = today.minusDays(historyDays - 1L);
		Map<Long, Long> soldByProduct = new HashMap<>();
		for (Object[] r : sellDetailsRepo.dailyQuantities(from, today)) {
			soldByProduct.merge(((Number) r[0]).longValue(), ((Number) r[2]).longValue(), Long::sum);
		}
		Map<String, Long> soldByProductPdv = new HashMap<>();
		for (Object[] r : sellDetailsRepo.quantitiesByProductAndPdv(from, today)) {
			soldByProductPdv.put(((Number) r[0]).longValue() + ":" + ((Number) r[1]).longValue(), ((Number) r[2]).longValue());
		}

		Map<String, List<Integer>> groups = new LinkedHashMap<>();
		for (int i = 0; i < entries.size(); i++) {
			groups.computeIfAbsent(entries.get(i).group(), k -> new ArrayList<>()).add(i);
		}

		List<ExpiryAlertDto> out = new ArrayList<>();
		for (List<Integer> idx : groups.values()) {
			Entry head = entries.get(idx.get(0));
			long sold = head.central()
					? soldByProduct.getOrDefault(head.productId(), 0L)
					: soldByProductPdv.getOrDefault(head.productId() + ":" + head.locationId(), 0L);
			double avg = sold / (double) historyDays;

			List<ExpiryAdvisor.Lot> lots = new ArrayList<>();
			for (int i : idx) {
				Entry e = entries.get(i);
				lots.add(new ExpiryAdvisor.Lot(i, e.batch().getExpiredDate(), e.qty(), e.batch().getProvider() != null));
			}
			for (ExpiryAdvisor.Advice a : ExpiryAdvisor.advise(lots, avg, today, returnMinDays)) {
				Entry e = entries.get((int) a.id());
				Provider p = e.batch().getProvider();
				out.add(ExpiryAlertDto.builder()
						.productId(e.productId())
						.productLabel(e.productLabel())
						.locationType(e.central() ? "CENTRAL" : "PDV")
						.magasinCentralId(e.central() ? e.locationId() : null)
						.pointDeVenteId(e.central() ? null : e.locationId())
						.locationLabel(e.locationLabel())
						.batchId(e.batch().getId())
						.batchNumber(e.batch().getNumber())
						.expiredDate(e.batch().getExpiredDate())
						.daysLeft(a.daysLeft())
						.qteDisponible(e.qty())
						.avgDailySales(Math.round(avg * 100.0) / 100.0)
						.expectedSold(a.expectedSold())
						.atRiskQty(a.atRiskQty())
						.costPrice(e.cost())
						.valueAtRisk(e.cost() == null ? null : e.cost().multiply(BigDecimal.valueOf(a.atRiskQty())))
						.providerId(p == null ? null : p.getId())
						.providerLabel(p == null ? null
								: (p.getDesignation() != null && !p.getDesignation().isBlank() ? p.getDesignation() : p.getCode()))
						.action(a.action().name())
						.build());
			}
		}
		out.sort(Comparator.comparing(ExpiryAlertDto::getDaysLeft)
				.thenComparing(ExpiryAlertDto::getProductLabel, String.CASE_INSENSITIVE_ORDER));
		return out;
	}

	private static int nz(Integer v) {
		return v == null ? 0 : v;
	}

	private static String productLabel(String name, Long id) {
		return name != null && !name.isBlank() ? name : String.valueOf(id);
	}
}
