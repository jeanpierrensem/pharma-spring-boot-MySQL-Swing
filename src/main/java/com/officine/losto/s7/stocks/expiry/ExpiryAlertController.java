package com.officine.losto.s7.stocks.expiry;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(value = "/api/stock-central/expiry-alerts", produces = "application/json")
public class ExpiryAlertController {

	private final ExpiryAlertService service;

	public ExpiryAlertController(ExpiryAlertService service) {
		this.service = service;
	}

	/** @param horizonDays lots expirant dans les N prochains jours (7 à 365, défaut 90) ; les lots périmés sont toujours inclus */
	@GetMapping
	public List<ExpiryAlertDto> alerts(@RequestParam(required = false) Integer horizonDays) {
		return service.alerts(horizonDays);
	}
}
