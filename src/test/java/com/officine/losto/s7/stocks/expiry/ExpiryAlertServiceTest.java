package com.officine.losto.s7.stocks.expiry;

import com.officine.losto.entity.Batch;
import com.officine.losto.entity.Product;
import com.officine.losto.entity.MagasinCentral;
import com.officine.losto.entity.PointDeVente;
import com.officine.losto.entity.Provider;
import com.officine.losto.entity.StockPdvLot;
import com.officine.losto.entity.StockCentral;
import com.officine.losto.model.SellDetailsRepo;
import com.officine.losto.s7.stocks.repository.StockCentralRepository;
import com.officine.losto.s7.stocks.repository.StockPdvLotRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ExpiryAlertServiceTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

	private final StockCentralRepository stock = mock(StockCentralRepository.class);
	private final StockPdvLotRepository pdvLots = mock(StockPdvLotRepository.class);
	private final SellDetailsRepo sells = mock(SellDetailsRepo.class);
	private final ExpiryAlertService service = new ExpiryAlertService(stock, pdvLots, sells, 90, 30, 90);

	private static StockCentral row(long productId, long batchId, int inDays, int qty, Provider provider) {
		return StockCentral.builder()
				.magasinCentral(MagasinCentral.builder().id(3L).libelle("MC").build())
				.product(Product.builder().id(productId).name("P" + productId).build())
				.batch(Batch.builder().id(batchId).number("L" + batchId).expiredDate(TODAY.plusDays(inDays))
						.quantity(qty).provider(provider).build())
				.qteDisponible(qty)
				.costPrice(new BigDecimal("10"))
				.build();
	}

	@Test
	void buildsAlertsSortedByUrgencyWithValueAtRisk() {
		Provider f = Provider.builder().id(7L).code("F").designation("Fournisseur").build();
		when(stock.findExpiringUntil(any())).thenReturn(List.of(
				row(1, 11, 60, 50, f),     // aucune vente → tout à risque, retour possible
				row(2, 22, -2, 8, null))); // périmé
		when(sells.dailyQuantities(any(), any())).thenReturn(List.of());

		var out = service.alerts(TODAY, 90);

		assertThat(out).extracting(ExpiryAlertDto::getBatchId).containsExactly(22L, 11L);
		assertThat(out.get(0).getAction()).isEqualTo("WITHDRAW");
		assertThat(out.get(0).getValueAtRisk()).isEqualByComparingTo("80");
		assertThat(out.get(1).getAction()).isEqualTo("RETURN");
		assertThat(out.get(1).getProviderLabel()).isEqualTo("Fournisseur");
		assertThat(out.get(1).getValueAtRisk()).isEqualByComparingTo("500");
	}

	@Test
	void usesProductSalesRateOverHistory() {
		when(stock.findExpiringUntil(any())).thenReturn(List.of(row(1, 11, 30, 50, null)));
		// 90 unités vendues sur 90 jours → 1/jour → 30 vendus avant l'échéance, 20 à risque
		when(sells.dailyQuantities(any(), any())).thenReturn(List.<Object[]>of(new Object[] {1L, TODAY.minusDays(5), 90L}));

		var a = service.alerts(TODAY, 90).get(0);
		assertThat(a.getAvgDailySales()).isEqualTo(1.0);
		assertThat(a.getExpectedSold()).isEqualTo(30);
		assertThat(a.getAtRiskQty()).isEqualTo(20);
		assertThat(a.getAction()).isEqualTo("PROMOTE");
	}

	@Test
	void pdvLotsUseTheSalesRateOfThatPointOfSale() {
		var pdv = PointDeVente.builder().id(9L).libelle("Officine A").build();
		var batch = Batch.builder().id(5L).number("L5").expiredDate(TODAY.plusDays(30)).quantity(40).build();
		var lot = StockPdvLot.builder().pointDeVente(pdv)
				.product(Product.builder().id(1L).name("P1").build()).batch(batch).qteDisponible(40).build();
		when(stock.findExpiringUntil(any())).thenReturn(List.of());
		when(pdvLots.findExpiringUntil(any())).thenReturn(List.of(lot));
		when(sells.dailyQuantities(any(), any())).thenReturn(List.of());
		// 90 unités vendues sur 90 jours dans CE point de vente → 1/jour → 30 vendus, 10 à risque
		when(sells.quantitiesByProductAndPdv(any(), any())).thenReturn(List.<Object[]>of(new Object[] {1L, 9L, 90L}));

		var a = service.alerts(TODAY, 90).get(0);
		assertThat(a.getLocationType()).isEqualTo("PDV");
		assertThat(a.getPointDeVenteId()).isEqualTo(9L);
		assertThat(a.getMagasinCentralId()).isNull();
		assertThat(a.getLocationLabel()).isEqualTo("Officine A");
		assertThat(a.getAtRiskQty()).isEqualTo(10);
	}

	@Test
	void sameLotInTwoStoresKeepsOneRowEach() {
		when(stock.findExpiringUntil(any())).thenReturn(List.of(row(1, 11, 30, 10, null), row(1, 11, 30, 15, null)));
		when(sells.dailyQuantities(any(), any())).thenReturn(List.of());
		var out = service.alerts(TODAY, 90);
		assertThat(out).hasSize(2);
		assertThat(out).extracting(ExpiryAlertDto::getQteDisponible).containsExactlyInAnyOrder(10, 15);
	}

	@Test
	void emptyWhenNothingExpires() {
		when(stock.findExpiringUntil(any())).thenReturn(List.of());
		assertThat(service.alerts(TODAY, 90)).isEmpty();
	}
}
