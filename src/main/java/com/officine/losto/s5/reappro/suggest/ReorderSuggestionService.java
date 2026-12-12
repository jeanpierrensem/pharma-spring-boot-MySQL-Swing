package com.officine.losto.s5.reappro.suggest;

import com.officine.losto.entity.Product;
import com.officine.losto.entity.Provider;
import com.officine.losto.model.OrderDetailsRepo;
import com.officine.losto.model.ProductRepo;
import com.officine.losto.model.ProviderRepo;
import com.officine.losto.model.ReceiptDetailsRepo;
import com.officine.losto.model.SellDetailsRepo;
import com.officine.losto.s7.stocks.repository.StockCentralRepository;
import com.officine.losto.s7.stocks.repository.StockPdvRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Orchestre les lectures (ventes, stocks) puis délègue le calcul à {@link ReorderCalculator}. */
@Service
public class ReorderSuggestionService {

	static final int MAX_HISTORY_DAYS = 365;
	static final int MAX_LEAD_DAYS = 90;

	private final SellDetailsRepo sellDetailsRepo;
	private final StockCentralRepository stockCentralRepository;
	private final StockPdvRepository stockPdvRepository;
	private final ProductRepo productRepo;
	private final ProviderRepo providerRepo;
	private final OrderDetailsRepo orderDetailsRepo;
	private final ReceiptDetailsRepo receiptDetailsRepo;
	private final int defaultHistoryDays;
	private final int defaultLeadTimeDays;
	private final int coverDays;
	private final double serviceFactor;
	private final SeasonalityEstimator.Config seasonality;

	public ReorderSuggestionService(
			SellDetailsRepo sellDetailsRepo,
			StockCentralRepository stockCentralRepository,
			StockPdvRepository stockPdvRepository,
			ProductRepo productRepo,
			ProviderRepo providerRepo,
			OrderDetailsRepo orderDetailsRepo,
			ReceiptDetailsRepo receiptDetailsRepo,
			@Value("${officine.reorder.history-days:90}") int defaultHistoryDays,
			@Value("${officine.reorder.lead-time-days:7}") int defaultLeadTimeDays,
			@Value("${officine.reorder.cover-days:14}") int coverDays,
			@Value("${officine.reorder.service-factor:1.65}") double serviceFactor,
			@Value("${officine.reorder.seasonality-enabled:true}") boolean seasonalityEnabled,
			@Value("${officine.reorder.seasonality-min-units:20}") int seasonalityMinUnits,
			@Value("${officine.reorder.seasonality-min-factor:0.5}") double seasonalityMinFactor,
			@Value("${officine.reorder.seasonality-max-factor:2.0}") double seasonalityMaxFactor,
			@Value("${officine.reorder.seasonality-weight:1.0}") double seasonalityWeight) {
		this.sellDetailsRepo = sellDetailsRepo;
		this.stockCentralRepository = stockCentralRepository;
		this.stockPdvRepository = stockPdvRepository;
		this.productRepo = productRepo;
		this.providerRepo = providerRepo;
		this.orderDetailsRepo = orderDetailsRepo;
		this.receiptDetailsRepo = receiptDetailsRepo;
		this.defaultHistoryDays = defaultHistoryDays;
		this.defaultLeadTimeDays = defaultLeadTimeDays;
		this.coverDays = coverDays;
		this.serviceFactor = serviceFactor;
		this.seasonality = new SeasonalityEstimator.Config(
				seasonalityEnabled, seasonalityMinUnits, seasonalityMinFactor, seasonalityMaxFactor, seasonalityWeight);
	}

	@Transactional(readOnly = true)
	public List<ReorderSuggestionDto> suggest(
			Integer historyDays, Integer leadTimeDays, boolean includeOk, Boolean useSeasonality) {
		int history = clamp(historyDays == null ? defaultHistoryDays : historyDays, 7, MAX_HISTORY_DAYS);
		int lead = clamp(leadTimeDays == null ? defaultLeadTimeDays : leadTimeDays, 0, MAX_LEAD_DAYS);
		boolean seasonal = useSeasonality == null ? seasonality.enabled() : useSeasonality;
		return suggest(LocalDate.now(), history, lead, includeOk, seasonal);
	}

	List<ReorderSuggestionDto> suggest(LocalDate today, int history, int lead, boolean includeOk) {
		return suggest(today, history, lead, includeOk, seasonality.enabled());
	}

	List<ReorderSuggestionDto> suggest(LocalDate today, int history, int lead, boolean includeOk, boolean seasonal) {
		LocalDate from = today.minusDays(history - 1L);
		Map<Long, int[]> salesByProduct = new HashMap<>();
		for (Object[] row : sellDetailsRepo.dailyQuantities(from, today)) {
			Long productId = ((Number) row[0]).longValue();
			LocalDate day = (LocalDate) row[1];
			int qty = ((Number) row[2]).intValue();
			int idx = (int) ChronoUnit.DAYS.between(from, day);
			if (idx < 0 || idx >= history) {
				continue;
			}
			salesByProduct.computeIfAbsent(productId, k -> new int[history])[idx] += qty;
		}

		// Même période l'an dernier (364 jours = 52 semaines, jours de la semaine alignés) :
		// d'abord l'historique équivalent, puis la période à venir (délai max + couverture).
		int maxFuture = MAX_LEAD_DAYS + coverDays;
		Map<Long, int[]> lastYear = new HashMap<>();
		if (seasonal) {
			LocalDate lyStart = from.minusDays(SeasonalityEstimator.YEAR_SHIFT_DAYS);
			int lyLen = history + maxFuture;
			for (Object[] row : sellDetailsRepo.dailyQuantities(lyStart, lyStart.plusDays(lyLen - 1L))) {
				int idx = (int) ChronoUnit.DAYS.between(lyStart, (LocalDate) row[1]);
				if (idx < 0 || idx >= lyLen) {
					continue;
				}
				lastYear.computeIfAbsent(((Number) row[0]).longValue(), k -> new int[lyLen])[idx] += ((Number) row[2]).intValue();
			}
		}

		Map<Long, Integer> stock = new HashMap<>();
		for (Object[] row : stockCentralRepository.totalsByProduct()) {
			stock.merge(((Number) row[0]).longValue(), ((Number) row[1]).intValue(), Integer::sum);
		}
		for (Object[] row : stockPdvRepository.totalsByProduct()) {
			stock.merge(((Number) row[0]).longValue(), ((Number) row[1]).intValue(), Integer::sum);
		}

		Map<Long, Integer> pending = pendingByProduct(orderDetailsRepo.openLines(), receiptDetailsRepo.receivedByLine());

		Set<Long> ids = new HashSet<>(salesByProduct.keySet());
		ids.addAll(stock.keySet());
		ids.addAll(pending.keySet());
		Map<Long, Product> products = new HashMap<>();
		for (Product p : productRepo.findAllById(ids)) {
			products.put(p.getId(), p);
		}

		Map<Long, Provider> providers = new HashMap<>();
		for (Provider pr : providerRepo.findAll()) {
			providers.put(pr.getId(), pr);
		}
		Map<Long, Long> providerOf = usualProviders(orderDetailsRepo.productProvidersMostRecentFirst());

		List<ReorderSuggestionDto> out = new ArrayList<>();
		for (Long id : ids) {
			Product product = products.get(id);
			if (product == null) {
				continue;
			}
			int[] daily = salesByProduct.getOrDefault(id, new int[history]);
			int stockQty = stock.getOrDefault(id, 0);
			int pendingQty = pending.getOrDefault(id, 0);
			Provider provider = providers.get(providerOf.get(id));
			int productLead = leadTimeFor(provider, lead);
			var params = new ReorderCalculator.Params(productLead, coverDays, serviceFactor);
			Double seasonalFactor = null;
			int[] ly = lastYear.get(id);
			if (seasonal && ly != null) {
				seasonalFactor = SeasonalityEstimator.factor(ly, history, productLead + coverDays, seasonality);
			}
			ReorderCalculator.Result r = ReorderCalculator.compute(daily, stockQty, pendingQty, params, seasonalFactor);
			if (r.urgency() == ReorderCalculator.Urgency.OK && !includeOk) {
				continue;
			}
			int sold = 0;
			for (int v : daily) {
				sold += v;
			}
			out.add(ReorderSuggestionDto.builder()
					.productId(id)
					.productLabel(label(product))
					.stockTotal(stockQty)
					.pendingQty(pendingQty)
					.providerId(provider == null ? null : provider.getId())
					.providerLabel(provider == null ? null : providerLabel(provider))
					.leadTimeDays(productLead)
					.soldInPeriod(sold)
					.avgDailySales(r.avgDailySales())
					.stdDailySales(r.stdDailySales())
					.safetyStock(r.safetyStock())
					.reorderPoint(r.reorderPoint())
					.daysOfCover(r.daysOfCover())
					.seasonalFactor(seasonalFactor)
					.suggestedQty(r.suggestedQty())
					.urgency(r.urgency().name())
					.build());
		}
		out.sort(Comparator
				.comparing((ReorderSuggestionDto d) -> ReorderCalculator.Urgency.valueOf(d.getUrgency()).ordinal())
				.thenComparing(d -> d.getDaysOfCover() == null ? Double.MAX_VALUE : d.getDaysOfCover())
				.thenComparing(ReorderSuggestionDto::getProductLabel, String.CASE_INSENSITIVE_ORDER));
		return out;
	}

	/**
	 * Quantité attendue par produit : pour chaque ligne de commande non soldée,
	 * max(0, commandé − déjà reçu).
	 *
	 * @param openLines  [ligneId, productId, quantité commandée]
	 * @param receivedByLine [ligneId, quantité reçue]
	 */
	static Map<Long, Integer> pendingByProduct(List<Object[]> openLines, List<Object[]> receivedByLine) {
		Map<Long, Integer> received = new HashMap<>();
		for (Object[] row : receivedByLine) {
			received.put(((Number) row[0]).longValue(), ((Number) row[1]).intValue());
		}
		Map<Long, Integer> out = new HashMap<>();
		for (Object[] row : openLines) {
			long lineId = ((Number) row[0]).longValue();
			long productId = ((Number) row[1]).longValue();
			int remaining = ((Number) row[2]).intValue() - received.getOrDefault(lineId, 0);
			if (remaining > 0) {
				out.merge(productId, remaining, Integer::sum);
			}
		}
		return out;
	}

	/** Fournisseur habituel : celui de la commande la plus récente ; l'entrée doit être triée du plus récent au plus ancien. */
	static Map<Long, Long> usualProviders(List<Object[]> mostRecentFirst) {
		Map<Long, Long> out = new HashMap<>();
		for (Object[] row : mostRecentFirst) {
			out.putIfAbsent(((Number) row[0]).longValue(), ((Number) row[1]).longValue());
		}
		return out;
	}

	/** Délai du fournisseur s'il est renseigné, sinon délai par défaut. */
	static int leadTimeFor(Provider provider, int defaultLead) {
		return provider != null && provider.getLeadTimeDays() != null
				? clamp(provider.getLeadTimeDays(), 0, MAX_LEAD_DAYS)
				: defaultLead;
	}

	private static String providerLabel(Provider p) {
		return p.getDesignation() != null && !p.getDesignation().isBlank() ? p.getDesignation() : p.getCode();
	}

	private static String label(Product p) {
		return p.getName() != null && !p.getName().isBlank() ? p.getName() : String.valueOf(p.getId());
	}

	private static int clamp(int v, int min, int max) {
		return Math.max(min, Math.min(max, v));
	}
}
