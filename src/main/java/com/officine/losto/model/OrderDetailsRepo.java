package com.officine.losto.model;

import com.officine.losto.entity.*;
import org.springframework.data.jpa.repository.*;

import java.util.*;


public interface OrderDetailsRepo extends JpaRepository<OrdersDetails, Long> {

    Optional<OrdersDetails> findById(Long id);

    long deleteByOrders(Orders order);

    /** Lignes des commandes non soldées (NON, PARTIELLE) : [ligneId, productId, quantité commandée]. */
    @Query("""
            select d.id, d.product.id, d.quantity
            from OrdersDetails d
            where d.product is not null and d.orders.statut <> com.officine.losto.entity.Statut.COMPLETE
            """)
    List<Object[]> openLines();

    /**
     * Commandes passées avec un fournisseur, de la plus récente à la plus ancienne :
     * [productId, providerId]. Sert à déterminer le fournisseur habituel d'un produit.
     */
    @Query("""
            select d.product.id, o.provider.id
            from OrdersDetails d join d.orders o
            where d.product is not null and o.provider is not null
            order by o.orderDate desc, o.id desc
            """)
    List<Object[]> productProvidersMostRecentFirst();

    OrdersDetails findByOrders(Orders order);
       
    /* @Query("SELECT r FROM Receipt_details r WHERE r.commandeLigne.id = :id")
     List<Receipt_details> findByCommandeLigneId(@Param("id") Long id);
     */

}
