package com.officine.losto.s7.stocks.lots;

import com.officine.losto.entity.Batch;
import com.officine.losto.entity.MouvementStock;
import com.officine.losto.s7.stocks.domain.ReferenceStockType;
import com.officine.losto.s7.stocks.domain.TypeMouvementStock;
import com.officine.losto.entity.PointDeVente;
import com.officine.losto.entity.Product;
import com.officine.losto.entity.Sell;
import com.officine.losto.entity.SellDetails;
import com.officine.losto.entity.StockPdv;
import com.officine.losto.entity.StockPdvLot;
import com.officine.losto.s7.stocks.repository.MouvementStockRepository;
import com.officine.losto.s7.stocks.repository.StockPdvLotRepository;
import com.officine.losto.s7.stocks.repository.StockPdvRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SaleStockServiceTest {

	private final StockPdvLotRepository lotRepo = mock(StockPdvLotRepository.class);
	private final StockPdvRepository stockPdvRepo = mock(StockPdvRepository.class);
	private final MouvementStockRepository mvtRepo = mock(MouvementStockRepository.class);
	private final SaleStockService service =
			new SaleStockService(new StockPdvLotService(lotRepo), stockPdvRepo, mvtRepo);

	private final PointDeVente pdv = PointDeVente.builder().id(2L).build();
	private final Product product = Product.builder().id(10L).name("P").build();

	private StockPdvLot lot(long batchId, int expiresInDays, int qty) {
		Batch b = Batch.builder().id(batchId).number("L" + batchId)
				.expiredDate(LocalDate.now().plusDays(expiresInDays)).quantity(qty).build();
		return StockPdvLot.builder().pointDeVente(pdv).product(product).batch(b).qteDisponible(qty).build();
	}

	private Sell ticket(int qty) {
		Sell s = Sell.builder().id(1L).number("T1").pointDeVente(pdv).lignes(new ArrayList<>()).build();
		s.getLignes().add(SellDetails.builder().sell(s).product(product).quantity(qty).discount(0)
				.price(new BigDecimal("5")).build());
		return s;
	}

	@Test
	void takesTheEarliestExpiringLotFirstAndSplitsTheLine() {
		StockPdvLot old = lot(1, 20, 4);
		StockPdvLot fresh = lot(2, 200, 50);
		when(lotRepo.findFefo(2L, 10L)).thenReturn(List.of(old, fresh)); // déjà trié FEFO par la requête
		StockPdv agg = StockPdv.builder().pointDeVente(pdv).product(product).qteDisponible(54).build();
		when(stockPdvRepo.findByPointDeVente_IdAndProduct_Id(2L, 10L)).thenReturn(Optional.of(agg));

		Sell sell = ticket(10);
		service.applyFefo(sell);

		assertThat(sell.getLignes()).hasSize(2);
		assertThat(sell.getLignes().get(0).getQuantity()).isEqualTo(4);
		assertThat(sell.getLignes().get(0).getBatch().getId()).isEqualTo(1L);
		assertThat(sell.getLignes().get(1).getQuantity()).isEqualTo(6);
		assertThat(sell.getLignes().get(1).getBatch().getId()).isEqualTo(2L);
		assertThat(sell.getLignes().get(1).getPrice()).isEqualByComparingTo("5");
		assertThat(old.getQteDisponible()).isZero();
		assertThat(fresh.getQteDisponible()).isEqualTo(44);
		assertThat(agg.getQteDisponible()).isEqualTo(44);
	}

	@Test
	void keepsTheSaleWhenLotsDoNotCoverTheQuantity() {
		StockPdvLot only = lot(1, 30, 3);
		when(lotRepo.findFefo(2L, 10L)).thenReturn(List.of(only));
		when(stockPdvRepo.findByPointDeVente_IdAndProduct_Id(2L, 10L)).thenReturn(Optional.empty());

		Sell sell = ticket(5);
		service.applyFefo(sell);

		assertThat(sell.getLignes()).hasSize(2);
		assertThat(sell.getLignes().get(0).getQuantity()).isEqualTo(3);
		assertThat(sell.getLignes().get(1).getQuantity()).isEqualTo(2);
		assertThat(sell.getLignes().get(1).getBatch()).isNull();
		assertThat(sell.getLignes().stream().mapToInt(SellDetails::getQuantity).sum()).isEqualTo(5);
	}

	@Test
	void leavesTheLineUntouchedWithoutAnyKnownLot() {
		when(lotRepo.findFefo(any(), any())).thenReturn(List.of());
		Sell sell = ticket(4);
		service.applyFefo(sell);
		assertThat(sell.getLignes()).hasSize(1);
		assertThat(sell.getLignes().get(0).getQuantity()).isEqualTo(4);
		assertThat(sell.getLignes().get(0).getBatch()).isNull();
	}

	@Test
	void doesNothingWithoutPointOfSale() {
		Sell sell = ticket(4);
		sell.setPointDeVente(null);
		service.applyFefo(sell);
		assertThat(sell.getLignes()).hasSize(1);
	}

	@Test
	void honoursAnExplicitlyChosenLot() {
		StockPdvLot chosen = lot(7, 300, 20);
		when(lotRepo.findByPointDeVente_IdAndProduct_IdAndBatch_Id(2L, 10L, 7L)).thenReturn(Optional.of(chosen));
		Sell sell = ticket(5);
		sell.getLignes().get(0).setBatch(chosen.getBatch());
		service.applyFefo(sell);
		assertThat(sell.getLignes()).hasSize(1);
		assertThat(chosen.getQteDisponible()).isEqualTo(15);
	}

	private MouvementStock sale(TypeMouvementStock type, int qty, Batch batch) {
		return MouvementStock.builder().product(product).batch(batch).pointDeVente(pdv)
				.typeMouvement(type).quantiteAlgebrique(qty).referenceType(ReferenceStockType.VENTE).referenceId(1L).build();
	}

	@Test
	void refundPutsTheSoldQuantitiesBackIntoTheSameLots() {
		StockPdvLot lotA = lot(1, 20, 0);
		when(mvtRepo.findByReferenceTypeAndReferenceId(ReferenceStockType.VENTE, 1L))
				.thenReturn(List.of(sale(TypeMouvementStock.SORTIE, -4, lotA.getBatch())));
		when(lotRepo.findByPointDeVente_IdAndProduct_IdAndBatch_Id(2L, 10L, 1L)).thenReturn(Optional.of(lotA));
		StockPdv agg = StockPdv.builder().pointDeVente(pdv).product(product).qteDisponible(10).build();
		when(stockPdvRepo.findByPointDeVente_IdAndProduct_Id(2L, 10L)).thenReturn(Optional.of(agg));

		service.restockRefund(ticket(4));

		assertThat(lotA.getQteDisponible()).isEqualTo(4);
		assertThat(agg.getQteDisponible()).isEqualTo(14);
	}

	@Test
	void refundIsAppliedOnlyOnce() {
		StockPdvLot lotA = lot(1, 20, 0);
		when(mvtRepo.findByReferenceTypeAndReferenceId(ReferenceStockType.VENTE, 1L)).thenReturn(List.of(
				sale(TypeMouvementStock.SORTIE, -4, lotA.getBatch()), sale(TypeMouvementStock.ENTREE, 4, lotA.getBatch())));
		service.restockRefund(ticket(4));
		assertThat(lotA.getQteDisponible()).isZero();
	}

	@Test
	void refundOfATicketWithoutStockMovementsChangesNothing() {
		when(mvtRepo.findByReferenceTypeAndReferenceId(ReferenceStockType.VENTE, 1L)).thenReturn(List.of());
		service.restockRefund(ticket(4));
		org.mockito.Mockito.verifyNoInteractions(stockPdvRepo);
	}

	@Test
	void recognisesTheRefundPaymentMode() {
		assertThat(SaleStockService.isRefundMode(" remboursement ")).isTrue();
		assertThat(SaleStockService.isRefundMode("Espèces")).isFalse();
		assertThat(SaleStockService.isRefundMode(null)).isFalse();
	}
}
