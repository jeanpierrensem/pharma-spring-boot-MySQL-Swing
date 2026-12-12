package com.officine.losto.s7.stocks.repository;

import com.officine.losto.entity.StockPdvLot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface StockPdvLotRepository extends JpaRepository<StockPdvLot, Long> {

	Optional<StockPdvLot> findByPointDeVente_IdAndProduct_IdAndBatch_Id(Long pdvId, Long productId, Long batchId);

	/** Lots en stock d'un point de vente (avec produit, lot et fournisseur chargés). */
	@Query("""
			select l from StockPdvLot l
			join fetch l.batch b
			join fetch l.product
			left join fetch b.provider
			where l.pointDeVente.id = :pdvId and l.qteDisponible > 0
			""")
	List<StockPdvLot> findInStockByPdv(@Param("pdvId") Long pdvId);

	/** Lots disponibles d'un produit dans un point de vente, le plus proche de sa date limite d'abord (FEFO). */
	@Query("""
			select l from StockPdvLot l join fetch l.batch b
			where l.pointDeVente.id = :pdvId and l.product.id = :productId and l.qteDisponible > 0
			order by case when b.expiredDate is null then 1 else 0 end, b.expiredDate, b.id
			""")
	List<StockPdvLot> findFefo(@Param("pdvId") Long pdvId, @Param("productId") Long productId);

	/** Lots en stock dont la date limite est au plus tard {@code limit} (déjà périmés inclus). */
	@Query("""
			select l from StockPdvLot l
			join fetch l.batch b
			join fetch l.product
			join fetch l.pointDeVente
			left join fetch b.provider
			where l.qteDisponible > 0 and b.expiredDate is not null and b.expiredDate <= :limit
			""")
	List<StockPdvLot> findExpiringUntil(@Param("limit") LocalDate limit);
}
