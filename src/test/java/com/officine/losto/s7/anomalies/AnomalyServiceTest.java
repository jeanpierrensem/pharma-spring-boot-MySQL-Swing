package com.officine.losto.s7.anomalies;

import com.officine.losto.config.AnomalyProperties;
import com.officine.losto.entity.AppUser;
import com.officine.losto.entity.MouvementStock;
import com.officine.losto.entity.PointDeVente;
import com.officine.losto.entity.Product;
import com.officine.losto.entity.Sell;
import com.officine.losto.model.SellDetailsRepo;
import com.officine.losto.model.SellRepo;
import com.officine.losto.s7.stocks.domain.TypeMouvementStock;
import com.officine.losto.s7.stocks.repository.MouvementStockRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AnomalyServiceTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 12, 12);

	private final SellRepo sells = mock(SellRepo.class);
	private final SellDetailsRepo lines = mock(SellDetailsRepo.class);
	private final MouvementStockRepository moves = mock(MouvementStockRepository.class);
	private final AnomalyService service = new AnomalyService(sells, lines, moves, AnomalyProperties.defaults());

	@Test
	void recomputesTheTicketTotalFromItsLines() {
		Sell s = Sell.builder().id(1L).number("T1").dateVente(TODAY).seller("A").paymentMode("Espèces")
				.totalPrice(new BigDecimal("9000")).amountReceived(new BigDecimal("9000")).changeGiven(BigDecimal.ZERO)
				.pointDeVente(PointDeVente.builder().id(2L).libelle("PDV").build()).build();
		when(sells.findBetween(any(), any())).thenReturn(List.of(s));
		// 2 × 2500 sans remise = 5000, mais le ticket annonce 9000
		when(lines.linesBetween(any(), any())).thenReturn(List.<Object[]>of(new Object[] {1L, 2, new BigDecimal("2500"), 0}));
		when(moves.findAdjustmentsSince(any(), any())).thenReturn(List.of());

		var out = service.detect(TODAY, 30);

		assertThat(out).hasSize(1);
		assertThat(out.get(0).type()).isEqualTo(Anomaly.Type.TICKET_TOTAL_MISMATCH);
		assertThat(out.get(0).baseline()).isEqualByComparingTo("5000");
	}

	@Test
	void turnsInventoryMovementsIntoAdjustments() {
		MouvementStock m = MouvementStock.builder().id(7L)
				.product(Product.builder().id(3L).name("Amoxicilline").build())
				.typeMouvement(TypeMouvementStock.AJUSTEMENT_INVENTAIRE).quantiteAlgebrique(-40)
				.costPrice(new BigDecimal("100")).dateMouvement(TODAY.atTime(10, 0))
				.appUser(AppUser.builder().name("Jean").build())
				.build();
		when(sells.findBetween(any(), any())).thenReturn(List.of());
		when(lines.linesBetween(any(), any())).thenReturn(List.of());
		when(moves.findAdjustmentsSince(any(), any())).thenReturn(List.of(m));

		var out = service.detect(TODAY, 30);

		assertThat(out).hasSize(1);
		assertThat(out.get(0).type()).isEqualTo(Anomaly.Type.INVENTORY_LOSS);
		assertThat(out.get(0).subject()).contains("Amoxicilline");
		assertThat(out.get(0).baseline()).isEqualByComparingTo("4000");
	}

	@Test
	void nothingToReportOnEmptyData() {
		when(sells.findBetween(any(), any())).thenReturn(List.of());
		when(lines.linesBetween(any(), any())).thenReturn(List.of());
		when(moves.findAdjustmentsSince(any(), any())).thenReturn(List.of());
		assertThat(service.detect(TODAY, 30)).isEmpty();
	}
}
