package com.officine.losto.s7.stocks.lots;

import com.officine.losto.entity.Batch;
import com.officine.losto.entity.MouvementStock;
import com.officine.losto.entity.PointDeVente;
import com.officine.losto.entity.Sell;
import com.officine.losto.entity.SellDetails;
import com.officine.losto.entity.StockPdv;
import com.officine.losto.entity.StockPdvLot;
import com.officine.losto.s7.stocks.domain.ReferenceStockType;
import com.officine.losto.s7.stocks.domain.TypeMouvementStock;
import com.officine.losto.s7.stocks.repository.MouvementStockRepository;
import com.officine.losto.s7.stocks.repository.StockPdvRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Sortie de stock d'un ticket : chaque ligne est affectée aux lots du point de vente selon la règle
 * FEFO (lot qui expire le plus tôt d'abord). Une ligne qui couvre plusieurs lots est scindée en
 * autant de lignes (même prix, un lot par ligne). La vente n'est jamais bloquée : la quantité que
 * les lots ne couvrent pas (stock historique sans lot) reste sur une ligne sans lot.
 */
@Service
public class SaleStockService {

	private final StockPdvLotService lots;
	private final StockPdvRepository stockPdvRepository;
	private final MouvementStockRepository mouvementStockRepository;

	public SaleStockService(
			StockPdvLotService lots,
			StockPdvRepository stockPdvRepository,
			MouvementStockRepository mouvementStockRepository) {
		this.lots = lots;
		this.stockPdvRepository = stockPdvRepository;
		this.mouvementStockRepository = mouvementStockRepository;
	}

	/** « Remboursement » (insensible à la casse) : même convention que le client JavaFX et le frontend. */
	public static boolean isRefundMode(String paymentMode) {
		return paymentMode != null && "remboursement".equalsIgnoreCase(paymentMode.trim());
	}

	/**
	 * Remise en stock d'un ticket remboursé : on rejoue à l'envers les sorties réellement enregistrées
	 * pour ce ticket (mêmes lots, même point de vente). Un ticket sans sortie (antérieur à la gestion
	 * des lots) ne change rien, et un ticket déjà remis en stock n'est pas traité deux fois.
	 */
	@Transactional
	public void restockRefund(Sell sell) {
		List<MouvementStock> moves =
				mouvementStockRepository.findByReferenceTypeAndReferenceId(ReferenceStockType.VENTE, sell.getId());
		boolean alreadyRestocked = moves.stream().anyMatch(m -> m.getTypeMouvement() == TypeMouvementStock.ENTREE);
		if (alreadyRestocked) {
			return;
		}
		for (MouvementStock m : moves) {
			if (m.getTypeMouvement() != TypeMouvementStock.SORTIE || m.getPointDeVente() == null) {
				continue;
			}
			int qty = -m.getQuantiteAlgebrique();
			if (qty <= 0) {
				continue;
			}
			PointDeVente pdv = m.getPointDeVente();
			lots.credit(pdv, m.getProduct(), m.getBatch(), qty);
			StockPdv agg = stockPdvRepository.findByPointDeVente_IdAndProduct_Id(pdv.getId(), m.getProduct().getId())
					.orElseGet(() -> StockPdv.builder().pointDeVente(pdv).product(m.getProduct())
							.qteDisponible(0).qteReservee(0).build());
			agg.setQteDisponible((agg.getQteDisponible() == null ? 0 : agg.getQteDisponible()) + qty);
			agg.setUpdatedAt(LocalDateTime.now());
			stockPdvRepository.save(agg);
			mouvementStockRepository.save(MouvementStock.builder()
					.product(m.getProduct())
					.batch(m.getBatch())
					.typeMouvement(TypeMouvementStock.ENTREE)
					.quantiteAlgebrique(qty)
					.referenceType(ReferenceStockType.VENTE)
					.referenceId(sell.getId())
					.site(pdv.getSite())
					.pointDeVente(pdv)
					.dateMouvement(LocalDateTime.now())
					.commentaire("REMBOURSEMENT ticket " + (sell.getNumber() == null ? sell.getId() : sell.getNumber()))
					.build());
		}
	}

	/** À appeler une fois le ticket enregistré (il a alors un id) ; sans point de vente, ne fait rien. */
	@Transactional
	public void applyFefo(Sell sell) {
		PointDeVente pdv = sell.getPointDeVente();
		if (pdv == null || sell.getLignes() == null) {
			return;
		}
		for (SellDetails line : new ArrayList<>(sell.getLignes())) {
			if (line.getProduct() == null || line.getQuantity() == null || line.getQuantity() <= 0) {
				continue;
			}
			consume(sell, pdv, line);
		}
	}

	private void consume(Sell sell, PointDeVente pdv, SellDetails line) {
		int total = line.getQuantity();
		List<StockPdvLot> candidates = new ArrayList<>();
		if (line.getBatch() != null) {
			lots.find(pdv.getId(), line.getProduct().getId(), line.getBatch().getId())
					.filter(l -> l.getQteDisponible() != null && l.getQteDisponible() > 0)
					.ifPresent(candidates::add);
		} else {
			candidates.addAll(lots.fefoLots(pdv.getId(), line.getProduct().getId()));
		}

		int remaining = total;
		boolean lineUsed = false;
		for (StockPdvLot lot : candidates) {
			if (remaining <= 0) {
				break;
			}
			int take = Math.min(remaining, lot.getQteDisponible());
			lots.debit(lot, take);
			SellDetails target = lineUsed ? copyOf(line, sell) : line;
			target.setQuantity(take);
			target.setBatch(lot.getBatch());
			if (lineUsed) {
				sell.getLignes().add(target);
			}
			lineUsed = true;
			movement(sell, pdv, line, lot.getBatch(), take);
			remaining -= take;
		}
		if (remaining > 0) {
			if (lineUsed) {
				SellDetails rest = copyOf(line, sell);
				rest.setQuantity(remaining);
				rest.setBatch(null);
				sell.getLignes().add(rest);
			}
			// Sans aucun lot connu, la ligne d'origine reste telle quelle (quantité complète).
			movement(sell, pdv, line, null, remaining);
		}
		decrementAggregate(pdv, line, total);
	}

	private void decrementAggregate(PointDeVente pdv, SellDetails line, int qty) {
		stockPdvRepository.findByPointDeVente_IdAndProduct_Id(pdv.getId(), line.getProduct().getId())
				.ifPresent((StockPdv sp) -> {
					int dispo = sp.getQteDisponible() == null ? 0 : sp.getQteDisponible();
					sp.setQteDisponible(Math.max(0, dispo - qty));
					sp.setUpdatedAt(LocalDateTime.now());
					stockPdvRepository.save(sp);
				});
	}

	private void movement(Sell sell, PointDeVente pdv, SellDetails line, Batch batch, int qty) {
		mouvementStockRepository.save(MouvementStock.builder()
				.product(line.getProduct())
				.batch(batch)
				.typeMouvement(TypeMouvementStock.SORTIE)
				.quantiteAlgebrique(-qty)
				.referenceType(ReferenceStockType.VENTE)
				.referenceId(sell.getId())
				.site(pdv.getSite())
				.pointDeVente(pdv)
				.dateMouvement(LocalDateTime.now())
				.commentaire("VENTE ticket " + (sell.getNumber() == null ? sell.getId() : sell.getNumber()))
				.build());
	}

	private static SellDetails copyOf(SellDetails src, Sell sell) {
		return SellDetails.builder()
				.sell(sell)
				.product(src.getProduct())
				.discount(src.getDiscount())
				.price(src.getPrice())
				.unitCostAtSale(src.getUnitCostAtSale())
				.quantity(src.getQuantity())
				.build();
	}
}
