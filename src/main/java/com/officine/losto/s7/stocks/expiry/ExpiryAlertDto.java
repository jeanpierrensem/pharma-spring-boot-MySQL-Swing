package com.officine.losto.s7.stocks.expiry;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Un lot proche de sa date limite (ou périmé) avec la décision conseillée. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExpiryAlertDto {
	private Long productId;
	private String productLabel;
	/** CENTRAL ou PDV. */
	private String locationType;
	private Long magasinCentralId;
	private Long pointDeVenteId;
	private String locationLabel;
	private Long batchId;
	private String batchNumber;
	private LocalDate expiredDate;
	/** Jours restants (négatif si périmé). */
	private Integer daysLeft;
	private Integer qteDisponible;
	private Double avgDailySales;
	/** Quantité qui devrait se vendre avant la date limite si ce lot sort en premier. */
	private Integer expectedSold;
	private Integer atRiskQty;
	private BigDecimal costPrice;
	/** atRiskQty × prix de revient. */
	private BigDecimal valueAtRisk;
	private Long providerId;
	private String providerLabel;
	/** WITHDRAW, RETURN, PROMOTE ou SELL_FIRST. */
	private String action;
}
