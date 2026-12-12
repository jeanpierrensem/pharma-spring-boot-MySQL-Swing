package com.officine.losto.s7.stocks.lots;

import com.officine.losto.entity.Batch;
import com.officine.losto.entity.PointDeVente;
import com.officine.losto.entity.Product;
import com.officine.losto.entity.StockPdvLot;
import com.officine.losto.s7.stocks.repository.StockPdvLotRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/** Tenue du détail par lot du stock d'un point de vente. */
@Service
public class StockPdvLotService {

	private final StockPdvLotRepository repo;

	public StockPdvLotService(StockPdvLotRepository repo) {
		this.repo = repo;
	}

	/** Ajoute {@code qty} au lot (le crée au besoin) : livraison depuis le magasin central. */
	@Transactional
	public void credit(PointDeVente pdv, Product product, Batch batch, int qty) {
		if (qty <= 0 || batch == null) {
			return;
		}
		StockPdvLot lot = repo.findByPointDeVente_IdAndProduct_IdAndBatch_Id(pdv.getId(), product.getId(), batch.getId())
				.orElseGet(() -> StockPdvLot.builder()
						.pointDeVente(pdv).product(product).batch(batch).qteDisponible(0).build());
		lot.setQteDisponible(nz(lot.getQteDisponible()) + qty);
		lot.setUpdatedAt(LocalDateTime.now());
		repo.save(lot);
	}

	/** Lots disponibles, FEFO. */
	@Transactional(readOnly = true)
	public List<StockPdvLot> fefoLots(Long pdvId, Long productId) {
		return repo.findFefo(pdvId, productId);
	}

	/** Retire {@code qty} d'un lot existant ; la quantité doit être disponible. */
	@Transactional
	public void debit(StockPdvLot lot, int qty) {
		int dispo = nz(lot.getQteDisponible());
		if (qty <= 0 || qty > dispo) {
			throw new IllegalArgumentException("Quantité de lot invalide : demandé=" + qty + ", disponible=" + dispo);
		}
		lot.setQteDisponible(dispo - qty);
		lot.setUpdatedAt(LocalDateTime.now());
		repo.save(lot);
	}

	@Transactional(readOnly = true)
	public java.util.Optional<StockPdvLot> find(Long pdvId, Long productId, Long batchId) {
		return repo.findByPointDeVente_IdAndProduct_IdAndBatch_Id(pdvId, productId, batchId);
	}

	private static int nz(Integer v) {
		return v == null ? 0 : v;
	}
}
