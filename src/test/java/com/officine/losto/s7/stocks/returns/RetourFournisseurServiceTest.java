package com.officine.losto.s7.stocks.returns;

import com.officine.losto.entity.Batch;
import com.officine.losto.entity.LigneRetourFournisseur;
import com.officine.losto.entity.MagasinCentral;
import com.officine.losto.entity.PointDeVente;
import com.officine.losto.entity.Product;
import com.officine.losto.entity.Provider;
import com.officine.losto.entity.RetourFournisseur;
import com.officine.losto.entity.StatutRetourFournisseur;
import com.officine.losto.entity.StockCentral;
import com.officine.losto.entity.StockPdv;
import com.officine.losto.entity.StockPdvLot;
import com.officine.losto.model.BatchRepo;
import com.officine.losto.model.ProductRepo;
import com.officine.losto.model.ProviderRepo;
import com.officine.losto.s1.organisation.repository.MagasinCentralRepository;
import com.officine.losto.s1.organisation.repository.PointDeVenteRepository;
import com.officine.losto.s7.stocks.lots.StockPdvLotService;
import com.officine.losto.s7.stocks.repository.MouvementStockRepository;
import com.officine.losto.s7.stocks.repository.StockCentralRepository;
import com.officine.losto.s7.stocks.repository.StockPdvLotRepository;
import com.officine.losto.s7.stocks.repository.StockPdvRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RetourFournisseurServiceTest {

	private final RetourFournisseurRepository repo = mock(RetourFournisseurRepository.class);
	private final StockCentralRepository central = mock(StockCentralRepository.class);
	private final StockPdvRepository stockPdv = mock(StockPdvRepository.class);
	private final StockPdvLotRepository lotRepo = mock(StockPdvLotRepository.class);
	private final MouvementStockRepository mvt = mock(MouvementStockRepository.class);
	private final RetourFournisseurService service = new RetourFournisseurService(
			repo, mock(ProviderRepo.class), mock(ProductRepo.class), mock(BatchRepo.class),
			mock(MagasinCentralRepository.class), mock(PointDeVenteRepository.class),
			central, stockPdv, new StockPdvLotService(lotRepo), mvt);

	private final Provider provider = Provider.builder().id(1L).code("F1").build();
	private final Product product = Product.builder().id(10L).name("P").build();
	private final Batch batch = Batch.builder().id(5L).number("L5").expiredDate(LocalDate.now().plusDays(40)).quantity(100).build();

	private RetourFournisseur draft(MagasinCentral mc, PointDeVente pdv, int qty) {
		RetourFournisseur r = RetourFournisseur.builder().id(1L).number("RF-1").dateRetour(LocalDate.now())
				.statut(StatutRetourFournisseur.BROUILLON).provider(provider).magasinCentral(mc).pointDeVente(pdv)
				.lignes(new ArrayList<>()).build();
		r.getLignes().add(LigneRetourFournisseur.builder().retour(r).product(product).batch(batch).quantity(qty)
				.unitCost(new BigDecimal("4")).build());
		when(repo.findById(1L)).thenReturn(Optional.of(r));
		when(repo.save(any())).thenAnswer(i -> i.getArgument(0));
		return r;
	}

	@Test
	void validatingFromTheCentralStoreRemovesTheQuantityAndTracesIt() {
		MagasinCentral mc = MagasinCentral.builder().id(3L).libelle("MC").build();
		draft(mc, null, 12);
		StockCentral sc = StockCentral.builder().qteDisponible(40).build();
		when(central.findByMagasinCentral_IdAndProduct_IdAndBatch_Id(3L, 10L, 5L)).thenReturn(Optional.of(sc));

		var out = service.valider(1L);

		assertThat(out.statut()).isEqualTo("VALIDE");
		assertThat(out.totalValue()).isEqualByComparingTo("48");
		assertThat(sc.getQteDisponible()).isEqualTo(28);
		verify(mvt).save(any());
	}

	@Test
	void validatingFromAPointOfSaleUsesTheLotAndTheAggregate() {
		PointDeVente pdv = PointDeVente.builder().id(2L).libelle("PDV").build();
		draft(null, pdv, 5);
		StockPdvLot lot = StockPdvLot.builder().pointDeVente(pdv).product(product).batch(batch).qteDisponible(8).build();
		StockPdv agg = StockPdv.builder().qteDisponible(20).build();
		when(lotRepo.findByPointDeVente_IdAndProduct_IdAndBatch_Id(2L, 10L, 5L)).thenReturn(Optional.of(lot));
		when(stockPdv.findByPointDeVente_IdAndProduct_Id(2L, 10L)).thenReturn(Optional.of(agg));

		var out = service.valider(1L);

		assertThat(out.sourceType()).isEqualTo("PDV");
		assertThat(lot.getQteDisponible()).isEqualTo(3);
		assertThat(agg.getQteDisponible()).isEqualTo(15);
	}

	@Test
	void refusesWhenTheCentralStockIsTooLow() {
		MagasinCentral mc = MagasinCentral.builder().id(3L).build();
		RetourFournisseur r = draft(mc, null, 50);
		StockCentral sc = StockCentral.builder().qteDisponible(10).build();
		when(central.findByMagasinCentral_IdAndProduct_IdAndBatch_Id(3L, 10L, 5L)).thenReturn(Optional.of(sc));

		assertThatThrownBy(() -> service.valider(1L)).isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("insuffisant");
		assertThat(r.getStatut()).isEqualTo(StatutRetourFournisseur.BROUILLON);
		verify(mvt, never()).save(any());
	}

	@Test
	void onlyADraftCanBeValidatedOrCancelled() {
		RetourFournisseur r = draft(MagasinCentral.builder().id(3L).build(), null, 1);
		r.setStatut(StatutRetourFournisseur.VALIDE);
		assertThatThrownBy(() -> service.valider(1L)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.annuler(1L)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> service.delete(1L)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void cancellingADraftDoesNotTouchTheStock() {
		draft(MagasinCentral.builder().id(3L).build(), null, 1);
		assertThat(service.annuler(1L).statut()).isEqualTo("ANNULE");
		verify(central, never()).save(any());
	}

	@Test
	void exactlyOneSourceIsRequired() {
		assertThatThrownBy(() -> RetourFournisseurService.validateSource(null, null))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> RetourFournisseurService.validateSource(1L, 2L))
				.isInstanceOf(IllegalArgumentException.class);
		RetourFournisseurService.validateSource(1L, null);
		RetourFournisseurService.validateSource(null, 2L);
	}

	@Test
	void aDraftCanBeEditedButNotAValidatedReturn() {
		RetourFournisseur r = draft(MagasinCentral.builder().id(3L).build(), null, 1);
		var req = new RetourFournisseurDtos.Request(1L, null, null, "DEFAUT", null, java.util.List.of());
		r.setStatut(StatutRetourFournisseur.VALIDE);
		assertThatThrownBy(() -> service.update(1L, req)).isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("BROUILLON");
	}

	@Test
	void aBatchOfAnotherSupplierCannotBeReturned() {
		Batch other = Batch.builder().id(9L).number("L9").provider(Provider.builder().id(99L).code("X").build()).build();
		assertThatThrownBy(() -> RetourFournisseurService.checkBatchBelongsTo(other, provider))
				.isInstanceOf(IllegalArgumentException.class).hasMessageContaining("autre fournisseur");
		RetourFournisseurService.checkBatchBelongsTo(batch, provider); // lot sans fournisseur : accepté
	}
}
