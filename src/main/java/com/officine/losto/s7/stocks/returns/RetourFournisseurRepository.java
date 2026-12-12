package com.officine.losto.s7.stocks.returns;

import com.officine.losto.entity.RetourFournisseur;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface RetourFournisseurRepository extends JpaRepository<RetourFournisseur, Long> {

	@Query("""
			select distinct r from RetourFournisseur r
			join fetch r.provider
			left join fetch r.magasinCentral
			left join fetch r.pointDeVente
			order by r.dateRetour desc, r.id desc
			""")
	List<RetourFournisseur> findAllDetailed();
}
