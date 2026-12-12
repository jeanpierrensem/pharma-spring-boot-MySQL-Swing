package com.officine.losto.s7.stocks.repository;

import com.officine.losto.entity.MouvementStock;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MouvementStockRepository extends JpaRepository<MouvementStock, Long> {

	@EntityGraph(attributePaths = "batch")
	@Override
	List<MouvementStock> findAll();

	@EntityGraph(attributePaths = "batch")
	List<MouvementStock> findByProduct_IdOrderByDateMouvementDesc(Long productId);

	@EntityGraph(attributePaths = "batch")
	List<MouvementStock> findBySite_IdOrderByDateMouvementDesc(Long siteId);

	@EntityGraph(attributePaths = "batch")
	List<MouvementStock> findByPointDeVente_IdOrderByDateMouvementDesc(Long pointDeVenteId);

	@EntityGraph(attributePaths = "batch")
	List<MouvementStock> findByBatch_Id(Long batchId);

	/** Mouvements manuels de type inventaire / correction depuis une date. */
	@org.springframework.data.jpa.repository.Query("""
			select m from MouvementStock m
			join fetch m.product
			left join fetch m.appUser
			left join fetch m.pointDeVente
			where m.typeMouvement in :types and m.dateMouvement >= :from
			""")
	List<MouvementStock> findAdjustmentsSince(
			@org.springframework.data.repository.query.Param("types") java.util.Collection<com.officine.losto.s7.stocks.domain.TypeMouvementStock> types,
			@org.springframework.data.repository.query.Param("from") java.time.LocalDateTime from);

	List<MouvementStock> findByReferenceTypeAndReferenceId(
			com.officine.losto.s7.stocks.domain.ReferenceStockType referenceType, Long referenceId);

	/** Solde des mouvements par lot et par point de vente : [pointDeVenteId, productId, batchId, solde]. */
	@org.springframework.data.jpa.repository.Query("""
			select m.pointDeVente.id, m.product.id, m.batch.id, sum(m.quantiteAlgebrique)
			from MouvementStock m
			where m.pointDeVente is not null and m.batch is not null
			group by m.pointDeVente.id, m.product.id, m.batch.id
			""")
	List<Object[]> netByPdvProductBatch();
}
