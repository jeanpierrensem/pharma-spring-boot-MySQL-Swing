package com.officine.losto.entity;

import com.fasterxml.jackson.annotation.JsonIdentityInfo;
import com.fasterxml.jackson.annotation.ObjectIdGenerators;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDateTime;

/**
 * Détail par lot du stock d'un point de vente. La somme des lots est inférieure ou égale à
 * {@link StockPdv#getQteDisponible()} : le reste correspond au stock historique sans lot connu.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
@SuperBuilder
@Entity
@Table(
        name = "STOCK_PDV_LOT",
        uniqueConstraints = @UniqueConstraint(
                name = "UK_STOCK_PDV_LOT",
                columnNames = {"POINT_DE_VENTE_ID", "PRODUCT_ID", "BATCH_ID"}))
@JsonIdentityInfo(generator = ObjectIdGenerators.PropertyGenerator.class, property = "id")
public final class StockPdvLot extends AbstractEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "POINT_DE_VENTE_ID", nullable = false)
    private PointDeVente pointDeVente;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "PRODUCT_ID", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "BATCH_ID", nullable = false)
    private Batch batch;

    @Column(name = "QTE_DISPONIBLE", nullable = false)
    private Integer qteDisponible;

    @Column(name = "UPDATED_AT")
    private LocalDateTime updatedAt;
}
