package com.officine.losto.s7.stocks.returns;

import com.officine.losto.s7.stocks.returns.RetourFournisseurDtos.Request;
import com.officine.losto.s7.stocks.returns.RetourFournisseurDtos.Response;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(value = "/api/retours-fournisseur", produces = "application/json")
public class RetourFournisseurController {

	private final RetourFournisseurService service;

	public RetourFournisseurController(RetourFournisseurService service) {
		this.service = service;
	}

	@GetMapping
	public List<Response> list() {
		return service.list();
	}

	@GetMapping("/{id}")
	public Response get(@PathVariable long id) {
		return service.get(id);
	}

	@PostMapping
	public Response create(@Valid @RequestBody Request request) {
		return service.create(request);
	}

	@PutMapping("/{id}")
	public Response update(@PathVariable long id, @Valid @RequestBody Request request) {
		return service.update(id, request);
	}

	@PostMapping("/{id}/valider")
	public Response valider(@PathVariable long id) {
		return service.valider(id);
	}

	@PostMapping("/{id}/annuler")
	public Response annuler(@PathVariable long id) {
		return service.annuler(id);
	}

	@DeleteMapping("/{id}")
	public void delete(@PathVariable long id) {
		service.delete(id);
	}
}
