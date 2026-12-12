package com.officine.losto.service;

import com.officine.losto.entity.*;

import java.time.*;
import java.util.*;

public interface SellService extends IService<Sell> {
    Sell loadByCode(String number);

    /** Le ticket est-il déjà au mode de paiement « Remboursement » ? (lu avant fusion d'une mise à jour) */
    boolean isRefunded(long id);

    /**
     * Mise à jour d'un ticket ; si elle le fait passer à « Remboursement » (et qu'il ne l'était pas),
     * les quantités sorties à la vente sont remises en stock.
     */
    Sell updateRestocking(Sell sell, boolean wasRefunded);

    List<Sell> findByCriteria(String number, String seller, String client, String sellType);

    /**
     * Filtre par site, point de caisse, période (date de vente), et utilisateur (vendeur) ayant enregistré.
     */
    List<Sell> findFiltered(
            Long siteId, Long pointDeVenteId, LocalDate from, LocalDate to, Long effectueeParUserId);
}
