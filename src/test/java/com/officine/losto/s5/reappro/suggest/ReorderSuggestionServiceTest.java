package com.officine.losto.s5.reappro.suggest;

import com.officine.losto.entity.Product;
import com.officine.losto.model.OrderDetailsRepo;
import com.officine.losto.entity.Provider;
import com.officine.losto.model.ProductRepo;
import com.officine.losto.model.ProviderRepo;
import com.officine.losto.model.ReceiptDetailsRepo;
import com.officine.losto.model.SellDetailsRepo;
import com.officine.losto.s7.stocks.repository.StockCentralRepository;
import com.officine.losto.s7.stocks.repository.StockPdvRepository;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReorderSuggestionServiceTest {

	private final SellDetailsRepo sells = mock(SellDetailsRepo.class);
	private final StockCentralRepository central = mock(StockCentralRepository.class);
	private final StockPdvRepository pdv = mock(StockPdvRepository.class);
	private final ProductRepo products = mock(ProductRepo.class);
	private final ProviderRepo providerRepo = mock(ProviderRepo.class);
	private final OrderDetailsRepo orderLines = mock(OrderDetailsRepo.class);
	private final ReceiptDetailsRepo receipts = mock(ReceiptDetailsRepo.class);
	private final ReorderSuggestionService service =
			new ReorderSuggestionService(sells, central, pdv, products, providerRepo, orderLines, receipts, 90, 7, 14, 1.65,
					false, 20, 0.5, 2.0, 1.0);

	private static Product product(long id, String name) {
		return Product.builder().id(id).name(name).build();
	}

	@Test
	void sumsCentralAndPdvStockAndSortsByUrgency() {
		LocalDate today = LocalDate.of(2026, 12, 11);
		List<Object[]> sales = new ArrayList<>();
		for (int i = 0; i < 90; i++) {
			LocalDate d = today.minusDays(i);
			sales.add(new Object[] {1L, d, 5L}); // produit 1 : 5/jour
			sales.add(new Object[] {2L, d, 5L}); // produit 2 : 5/jour
			sales.add(new Object[] {3L, d, 1L}); // produit 3 : 1/jour
		}
		when(sells.dailyQuantities(any(), any())).thenReturn(sales);
		when(central.totalsByProduct()).thenReturn(List.of(new Object[] {1L, 0L}, new Object[] {2L, 20L}, new Object[] {3L, 500L}));
		when(pdv.totalsByProduct()).thenReturn(List.<Object[]>of(new Object[] {2L, 10L}));
		when(products.findAllById(any())).thenReturn(List.of(product(1, "A"), product(2, "B"), product(3, "C")));

		var out = service.suggest(today, 90, 7, false);

		assertThat(out).extracting(ReorderSuggestionDto::getProductId).containsExactly(1L, 2L);
		assertThat(out.get(0).getUrgency()).isEqualTo("CRITICAL");
		assertThat(out.get(1).getStockTotal()).isEqualTo(30);
		assertThat(out.get(1).getSoldInPeriod()).isEqualTo(450);
	}

	@Test
	void includeOkReturnsEveryProduct() {
		LocalDate today = LocalDate.of(2026, 12, 11);
		when(sells.dailyQuantities(any(), any())).thenReturn(List.<Object[]>of(new Object[] {3L, today, 1L}));
		when(central.totalsByProduct()).thenReturn(List.<Object[]>of(new Object[] {3L, 500L}));
		when(pdv.totalsByProduct()).thenReturn(List.of());
		when(products.findAllById(any())).thenReturn(List.of(product(3, "C")));

		assertThat(service.suggest(today, 90, 7, false)).isEmpty();
		assertThat(service.suggest(today, 90, 7, true)).hasSize(1);
	}

	@Test
	void ignoresSalesOutsideWindow() {
		LocalDate today = LocalDate.of(2026, 12, 11);
		when(sells.dailyQuantities(any(), any())).thenReturn(List.<Object[]>of(new Object[] {1L, today.minusDays(400), 99L}));
		when(central.totalsByProduct()).thenReturn(List.<Object[]>of(new Object[] {1L, 0L}));
		when(pdv.totalsByProduct()).thenReturn(List.of());
		when(products.findAllById(any())).thenReturn(List.of(product(1, "A")));

		assertThat(service.suggest(today, 90, 7, false)).isEmpty();
	}

	@Test
	void pendingOrderIsDeductedFromSuggestion() {
		LocalDate today = LocalDate.of(2026, 12, 11);
		List<Object[]> sales = new ArrayList<>();
		for (int i = 0; i < 90; i++) {
			sales.add(new Object[] {1L, today.minusDays(i), 5L}); // 5/jour, cible = 105
		}
		when(sells.dailyQuantities(any(), any())).thenReturn(sales);
		when(central.totalsByProduct()).thenReturn(List.<Object[]>of(new Object[] {1L, 0L}));
		when(pdv.totalsByProduct()).thenReturn(List.of());
		when(products.findAllById(any())).thenReturn(List.of(product(1, "A")));

		assertThat(service.suggest(today, 90, 7, false).get(0).getSuggestedQty()).isEqualTo(105);

		// Ligne 10 : 200 commandés, 50 reçus → 150 attendus, ce qui couvre le besoin.
		when(orderLines.openLines()).thenReturn(List.<Object[]>of(new Object[] {10L, 1L, 200L}));
		when(receipts.receivedByLine()).thenReturn(List.<Object[]>of(new Object[] {10L, 50L}));
		assertThat(service.suggest(today, 90, 7, false)).isEmpty();
		var all = service.suggest(today, 90, 7, true);
		assertThat(all.get(0).getPendingQty()).isEqualTo(150);
	}

	@Test
	void pendingByProductIgnoresFullyReceivedLinesAndSumsTheRest() {
		var out = ReorderSuggestionService.pendingByProduct(
				List.of(new Object[] {1L, 7L, 10L}, new Object[] {2L, 7L, 5L}, new Object[] {3L, 8L, 4L}),
				List.<Object[]>of(new Object[] {1L, 10L}, new Object[] {2L, 1L}, new Object[] {3L, 9L}));
		assertThat(out).containsEntry(7L, 4).doesNotContainKey(8L);
	}

	@Test
	void supplierLeadTimeOverridesDefault() {
		LocalDate today = LocalDate.of(2026, 12, 11);
		List<Object[]> sales = new ArrayList<>();
		for (int i = 0; i < 90; i++) {
			sales.add(new Object[] {1L, today.minusDays(i), 10L}); // 10/jour
		}
		when(sells.dailyQuantities(any(), any())).thenReturn(sales);
		when(central.totalsByProduct()).thenReturn(List.<Object[]>of(new Object[] {1L, 80L}));
		when(pdv.totalsByProduct()).thenReturn(List.of());
		when(products.findAllById(any())).thenReturn(List.of(product(1, "A")));

		// Délai par défaut 7 j : seuil 70, stock 80 → rien à commander.
		assertThat(service.suggest(today, 90, 7, false)).isEmpty();

		// Le produit a déjà été commandé chez F1 (délai 14 j) : seuil 140, stock 80 → à commander.
		Provider f1 = Provider.builder().id(5L).code("F1").designation("Fournisseur 1").leadTimeDays(14).build();
		when(providerRepo.findAll()).thenReturn(List.of(f1));
		when(orderLines.productProvidersMostRecentFirst()).thenReturn(List.<Object[]>of(new Object[] {1L, 5L}));

		var out = service.suggest(today, 90, 7, false);
		assertThat(out).hasSize(1);
		assertThat(out.get(0).getLeadTimeDays()).isEqualTo(14);
		assertThat(out.get(0).getProviderId()).isEqualTo(5L);
		assertThat(out.get(0).getProviderLabel()).isEqualTo("Fournisseur 1");
		assertThat(out.get(0).getSuggestedQty()).isEqualTo(200); // 10 × (14 + 14) − 80
	}

	@Test
	void usualProviderIsTheMostRecentOne() {
		var out = ReorderSuggestionService.usualProviders(
				List.of(new Object[] {1L, 9L}, new Object[] {1L, 3L}, new Object[] {2L, 3L}));
		assertThat(out).containsEntry(1L, 9L).containsEntry(2L, 3L);
	}

	@Test
	void leadTimeFallsBackToDefault() {
		assertThat(ReorderSuggestionService.leadTimeFor(null, 7)).isEqualTo(7);
		assertThat(ReorderSuggestionService.leadTimeFor(Provider.builder().build(), 7)).isEqualTo(7);
		assertThat(ReorderSuggestionService.leadTimeFor(Provider.builder().leadTimeDays(0).build(), 7)).isZero();
		assertThat(ReorderSuggestionService.leadTimeFor(Provider.builder().leadTimeDays(500).build(), 7)).isEqualTo(90);
	}

	@Test
	void lastYearsSeasonRaisesTheSuggestion() {
		LocalDate today = LocalDate.of(2026, 12, 11);
		LocalDate from = today.minusDays(89);
		LocalDate lyStart = from.minusDays(364);
		List<Object[]> now = new ArrayList<>();
		for (int i = 0; i < 90; i++) {
			now.add(new Object[] {1L, today.minusDays(i), 1L}); // 1/jour en ce moment
		}
		List<Object[]> lastYear = new ArrayList<>();
		for (int i = 0; i < 90; i++) {
			lastYear.add(new Object[] {1L, lyStart.plusDays(i), 1L}); // 1/jour l'an dernier sur la même période
		}
		for (int i = 90; i < 111; i++) {
			lastYear.add(new Object[] {1L, lyStart.plusDays(i), 3L}); // puis 3/jour pendant les 21 jours à venir
		}
		when(sells.dailyQuantities(eq(from), eq(today))).thenReturn(now);
		when(sells.dailyQuantities(eq(lyStart), any())).thenReturn(lastYear);
		when(central.totalsByProduct()).thenReturn(List.<Object[]>of(new Object[] {1L, 10L}));
		when(pdv.totalsByProduct()).thenReturn(List.of());
		when(products.findAllById(any())).thenReturn(List.of(product(1, "A")));

		// Sans saisonnalité : 1/jour, seuil 7 < stock 10 → rien à commander.
		assertThat(service.suggest(today, 90, 7, false, false)).isEmpty();

		// Avec : ×2 (plafond) → 2/jour, seuil 14 > stock 10 → à commander, cible 2 × 21 = 42.
		var out = service.suggest(today, 90, 7, false, true);
		assertThat(out).hasSize(1);
		assertThat(out.get(0).getSeasonalFactor()).isEqualTo(2.0);
		assertThat(out.get(0).getSuggestedQty()).isEqualTo(32);
	}

	@Test
	void noSalesLastYearMeansNoSeasonalFactor() {
		LocalDate today = LocalDate.of(2026, 12, 11);
		LocalDate from = today.minusDays(89);
		List<Object[]> now = new ArrayList<>();
		for (int i = 0; i < 90; i++) {
			now.add(new Object[] {1L, today.minusDays(i), 5L});
		}
		when(sells.dailyQuantities(eq(from), eq(today))).thenReturn(now);
		when(sells.dailyQuantities(eq(from.minusDays(364)), any())).thenReturn(List.of());
		when(central.totalsByProduct()).thenReturn(List.<Object[]>of(new Object[] {1L, 0L}));
		when(pdv.totalsByProduct()).thenReturn(List.of());
		when(products.findAllById(any())).thenReturn(List.of(product(1, "A")));

		var out = service.suggest(today, 90, 7, false, true);
		assertThat(out.get(0).getSeasonalFactor()).isNull();
		assertThat(out.get(0).getSuggestedQty()).isEqualTo(105); // identique à la version sans saisonnalité
	}
}
