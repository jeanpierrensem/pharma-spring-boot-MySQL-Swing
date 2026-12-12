package com.officine.losto.entity;

import com.fasterxml.jackson.annotation.JsonIdentityInfo;
import com.fasterxml.jackson.annotation.ObjectIdGenerators;
import jakarta.persistence.*;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Document de retour de marchandises à un fournisseur (péremption, défaut...). */
@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true, onlyExplicitlyIncluded = true)
@SuperBuilder
@Entity
@Table(name = "RETOUR_FOURNISSEUR")
@JsonIdentityInfo(generator = ObjectIdGenerators.PropertyGenerator.class, property = "id")
public final class RetourFournisseur extends AbstractEntity {

    @Column(name = "NUMBER", nullable = false, length = 64)
    private String number;

    @Column(name = "DATE_RETOUR", nullable = false)
    private LocalDate dateRetour;

    @Enumerated(EnumType.STRING)
    @Column(name = "STATUT", nullable = false, length = 16)
    private StatutRetourFournisseur statut;

    /** PEREMPTION, DEFAUT ou AUTRE. */
    @Column(name = "MOTIF", length = 32)
    private String motif;

    @Column(name = "COMMENTAIRE", length = 512)
    private String commentaire;

    @Column(name = "CREATED_BY", length = 100)
    private String createdBy;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "PROVIDER_ID", nullable = false)
    private Provider provider;

    /** Source du stock : exactement l'un des deux, magasin central ou point de vente. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "MAGASIN_CENTRAL_ID")
    private MagasinCentral magasinCentral;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "POINT_DE_VENTE_ID")
    private PointDeVente pointDeVente;

    @OneToMany(mappedBy = "retour", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<LigneRetourFournisseur> lignes = new ArrayList<>();
}
