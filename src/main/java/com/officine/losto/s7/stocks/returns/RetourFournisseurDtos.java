package com.officine.losto.s7.stocks.returns;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Contrats d'API du retour fournisseur. */
public final class RetourFournisseurDtos {

	private RetourFournisseurDtos() {
	}

	public record LineRequest(
			@NotNull Long productId,
			@NotNull Long batchId,
			@NotNull @Min(1) Integer quantity,
			BigDecimal unitCost) {
	}

	/** Exactement un des deux : {@code magasinCentralId} ou {@code pointDeVenteId}. */
	public record Request(
			@NotNull Long providerId,
			Long magasinCentralId,
			Long pointDeVenteId,
			@Size(max = 32) String motif,
			@Size(max = 512) String commentaire,
			@NotEmpty @Valid List<LineRequest> lines) {
	}

	public record LineResponse(
			Long id, Long productId, String productLabel, Long batchId, String batchNumber,
			LocalDate expiredDate, Integer quantity, BigDecimal unitCost) {
	}

	public record Response(
			Long id,
			String number,
			LocalDate date,
			String statut,
			String motif,
			String commentaire,
			String createdBy,
			Long providerId,
			String providerLabel,
			/** CENTRAL ou PDV. */
			String sourceType,
			Long sourceId,
			String sourceLabel,
			BigDecimal totalValue,
			List<LineResponse> lines) {
	}
}
