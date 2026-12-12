package com.officine.losto.s7.stocks.lots;

import com.officine.losto.entity.Batch;
import com.officine.losto.entity.StockPdv;
import com.officine.losto.entity.StockPdvLot;
import com.officine.losto.model.BatchRepo;
import com.officine.losto.s7.stocks.repository.MouvementStockRepository;
import com.officine.losto.s7.stocks.repository.StockPdvLotRepository;
import com.officine.losto.s7.stocks.repository.StockPdvRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reprise du stock existant des points de vente : crée les lots manquants d'après les mouvements. */
@Service
public class StockPdvLotAdminService {

	public record RebuildResult(int groups, int lotsCreated) {
	}

	private final MouvementStockRepository mouvementRepo;
	private final StockPdvLotRepository lotRepo;
	private final StockPdvRepository stockPdvRepository;
	private final BatchRepo batchRepo;

	public StockPdvLotAdminService(
			MouvementStockRepository mouvementRepo,
			StockPdvLotRepository lotRepo,
			StockPdvRepository stockPdvRepository,
			BatchRepo batchRepo) {
		this.mouvementRepo = mouvementRepo;
		this.lotRepo = lotRepo;
		this.stockPdvRepository = stockPdvRepository;
		this.batchRepo = batchRepo;
	}

	/**
	 * Idempotent : un couple (point de vente, produit) qui a déjà au moins un lot n'est pas touché ;
	 * on peut donc relancer la reprise sans risque.
	 */
	@Transactional
	public RebuildResult rebuild() {
		Map<String, StockPdv> aggregates = new HashMap<>();
		for (StockPdv sp : stockPdvRepository.findAll()) {
			aggregates.put(sp.getPointDeVente().getId() + ":" + sp.getProduct().getId(), sp);
		}
		Set<String> alreadyHasLots = new HashSet<>();
		for (StockPdvLot l : lotRepo.findAll()) {
			alreadyHasLots.add(l.getPointDeVente().getId() + ":" + l.getProduct().getId());
		}

		Map<String, List<Object[]>> byGroup = new LinkedHashMap<>();
		Set<Long> batchIds = new HashSet<>();
		for (Object[] r : mouvementRepo.netByPdvProductBatch()) {
			String key = ((Number) r[0]).longValue() + ":" + ((Number) r[1]).longValue();
			byGroup.computeIfAbsent(key, k -> new ArrayList<>()).add(r);
			batchIds.add(((Number) r[2]).longValue());
		}
		Map<Long, Batch> batches = new HashMap<>();
		for (Batch b : batchRepo.findAllById(batchIds)) {
			batches.put(b.getId(), b);
		}

		int groups = 0;
		int created = 0;
		for (Map.Entry<String, List<Object[]>> e : byGroup.entrySet()) {
			StockPdv agg = aggregates.get(e.getKey());
			if (agg == null || alreadyHasLots.contains(e.getKey())) {
				continue;
			}
			List<LotBackfill.Net> nets = new ArrayList<>();
			for (Object[] r : e.getValue()) {
				long batchId = ((Number) r[2]).longValue();
				Batch b = batches.get(batchId);
				if (b != null) {
					nets.add(new LotBackfill.Net(batchId, b.getExpiredDate(), ((Number) r[3]).intValue()));
				}
			}
			int stock = agg.getQteDisponible() == null ? 0 : agg.getQteDisponible();
			List<LotBackfill.Alloc> allocs = LotBackfill.compute(nets, stock);
			if (allocs.isEmpty()) {
				continue;
			}
			groups++;
			for (LotBackfill.Alloc a : allocs) {
				lotRepo.save(StockPdvLot.builder()
						.pointDeVente(agg.getPointDeVente())
						.product(agg.getProduct())
						.batch(batches.get(a.batchId()))
						.qteDisponible(a.quantity())
						.updatedAt(LocalDateTime.now())
						.build());
				created++;
			}
		}
		return new RebuildResult(groups, created);
	}
}
