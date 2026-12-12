package com.officine.losto.s7.stocks.lots;

import com.officine.losto.entity.Provider;
import com.officine.losto.entity.StockPdvLot;
import com.officine.losto.s7.stocks.repository.StockPdvLotRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping(value = "/api/stock-pdv/lots", produces = "application/json")
public class StockPdvLotController {

	public record LotDto(
			Long id, Long pointDeVenteId, Long productId, String productLabel, Long batchId, String batchNumber,
			LocalDate expiredDate, Long providerId, Integer qteDisponible) {
	}

	private final StockPdvLotRepository repo;
	private final StockPdvLotAdminService admin;

	public StockPdvLotController(StockPdvLotRepository repo, StockPdvLotAdminService admin) {
		this.repo = repo;
		this.admin = admin;
	}

	/** Lots en stock d'un point de vente. */
	@GetMapping
	@Transactional(readOnly = true)
	public List<LotDto> list(@RequestParam long pointDeVenteId) {
		return repo.findInStockByPdv(pointDeVenteId).stream().map(StockPdvLotController::toDto).toList();
	}

	/** Reprise du stock existant : crée les lots manquants d'après les mouvements (idempotent). */
	@PostMapping("/rebuild")
	public StockPdvLotAdminService.RebuildResult rebuild() {
		return admin.rebuild();
	}

	private static LotDto toDto(StockPdvLot l) {
		Provider p = l.getBatch().getProvider();
		String name = l.getProduct().getName();
		return new LotDto(
				l.getId(), l.getPointDeVente().getId(), l.getProduct().getId(),
				name != null && !name.isBlank() ? name : String.valueOf(l.getProduct().getId()),
				l.getBatch().getId(), l.getBatch().getNumber(), l.getBatch().getExpiredDate(),
				p == null ? null : p.getId(), l.getQteDisponible());
	}
}
