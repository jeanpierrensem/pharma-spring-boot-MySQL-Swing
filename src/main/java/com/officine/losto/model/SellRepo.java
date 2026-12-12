package com.officine.losto.model;

import com.officine.losto.entity.*;
import org.springframework.data.jpa.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.lang.*;

import java.util.*;

public interface SellRepo extends JpaRepository<Sell, Long>, JpaSpecificationExecutor<Sell> {

    @EntityGraph(type = org.springframework.data.jpa.repository.EntityGraph.EntityGraphType.LOAD, attributePaths = {
            "lignes", "lignes.product", "site", "pointDeVente", "effectueePar"
    })
    @NonNull
    @Override
    Optional<Sell> findById(@NonNull Long id);

    @EntityGraph(type = org.springframework.data.jpa.repository.EntityGraph.EntityGraphType.LOAD, attributePaths = {
            "lignes", "lignes.product", "site", "pointDeVente", "effectueePar"
    })
    Sell findByNumber(String number);

    /** Tickets d'une période avec leur point de vente (détection d'anomalies). */
    @org.springframework.data.jpa.repository.Query("""
            select s from Sell s left join fetch s.pointDeVente
            where s.dateVente between :from and :to
            """)
    List<Sell> findBetween(
            @org.springframework.data.repository.query.Param("from") java.time.LocalDate from,
            @org.springframework.data.repository.query.Param("to") java.time.LocalDate to);

    boolean existsByNumber(String number);

    @EntityGraph(type = org.springframework.data.jpa.repository.EntityGraph.EntityGraphType.LOAD, attributePaths = {
            "lignes", "lignes.product", "site", "pointDeVente", "effectueePar"
    })
    @NonNull
    @Override
    List<Sell> findAll();

    @EntityGraph(type = org.springframework.data.jpa.repository.EntityGraph.EntityGraphType.LOAD, attributePaths = {
            "lignes", "lignes.product", "site", "pointDeVente", "effectueePar"
    })
    @NonNull
    @Override
    List<Sell> findAll(Specification<Sell> spec);
}
