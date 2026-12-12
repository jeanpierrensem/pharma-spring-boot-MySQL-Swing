package com.officine.losto.model;

import com.officine.losto.entity.*;
import org.springframework.data.jpa.repository.*;

import java.util.*;


public interface SellDetailsRepo extends JpaRepository<SellDetails, Long> {
    //long deleteByLigneVente(LigneVente ligneVente );
    List<SellDetails> findBySell(Sell sell);

    /** Quantités vendues par produit et par jour (tickets remboursés exclus) : [productId, date, quantité]. */
    @org.springframework.data.jpa.repository.Query("""
            select d.product.id, s.dateVente, sum(d.quantity)
            from SellDetails d join d.sell s
            where d.product is not null
              and s.dateVente between :from and :to
              and (s.paymentStatus is null or s.paymentStatus <> 'REMBOURSE')
              and (s.paymentMode is null or lower(s.paymentMode) <> 'remboursement')
            group by d.product.id, s.dateVente
            """)
    List<Object[]> dailyQuantities(
            @org.springframework.data.repository.query.Param("from") java.time.LocalDate from,
            @org.springframework.data.repository.query.Param("to") java.time.LocalDate to);
    /// List<SellDetails> findBySellContainingOrProductContaining(Sell sell, Product product);
     /*@Query("SELECT r FROM Sell_details r WHERE r.sell.id = :id")
     List<Sell_details> findById(@Param("id") Long id);*/

    /** Quantités vendues par produit et par point de vente (tickets remboursés exclus) : [productId, pointDeVenteId, quantité]. */
    @org.springframework.data.jpa.repository.Query("""
            select d.product.id, s.pointDeVente.id, sum(d.quantity)
            from SellDetails d join d.sell s
            where d.product is not null and s.pointDeVente is not null
              and s.dateVente between :from and :to
              and (s.paymentStatus is null or s.paymentStatus <> 'REMBOURSE')
              and (s.paymentMode is null or lower(s.paymentMode) <> 'remboursement')
            group by d.product.id, s.pointDeVente.id
            """)
    List<Object[]> quantitiesByProductAndPdv(
            @org.springframework.data.repository.query.Param("from") java.time.LocalDate from,
            @org.springframework.data.repository.query.Param("to") java.time.LocalDate to);

    /** Lignes de tickets d'une période : [sellId, quantité, prix unitaire, remise %]. */
    @org.springframework.data.jpa.repository.Query("""
            select d.sell.id, d.quantity, d.price, d.discount
            from SellDetails d
            where d.sell.dateVente between :from and :to
            """)
    List<Object[]> linesBetween(
            @org.springframework.data.repository.query.Param("from") java.time.LocalDate from,
            @org.springframework.data.repository.query.Param("to") java.time.LocalDate to);
}
