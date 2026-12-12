package com.officine.losto.s7.stocks.returns;

import com.officine.losto.entity.Batch;
import com.officine.losto.entity.LigneRetourFournisseur;
import com.officine.losto.entity.MagasinCentral;
import com.officine.losto.entity.MouvementStock;
import com.officine.losto.entity.PointDeVente;
import com.officine.losto.entity.Product;
import com.officine.losto.entity.Provider;
import com.officine.losto.entity.RetourFournisseur;
import com.officine.losto.entity.StatutRetourFournisseur;
import com.officine.losto.entity.StockCentral;
import com.officine.losto.entity.StockPdv;
import com.officine.losto.entity.StockPdvLot;
import com.officine.losto.model.BatchRepo;
import com.officine.losto.model.ProductRepo;
import com.officine.losto.model.ProviderRepo;
import com.officine.losto.s1.organisation.exception.ResourceNotFoundException;
import com.officine.losto.s1.organisation.repository.MagasinCentralRepository;
import com.officine.losto.s1.organisation.repository.PointDeVenteRepository;
import com.officine.losto.s7.stocks.domain.ReferenceStockType;
import com.officine.losto.s7.stocks.domain.TypeMouvementStock;
import com.officine.losto.s7.stocks.lots.StockPdvLotService;
import com.officine.losto.s7.stocks.repository.MouvementStockRepository;
import com.officine.losto.s7.stocks.repository.StockCentralRepository;
import com.officine.losto.s7.stocks.repository.StockPdvRepository;
import com.officine.losto.s7.stocks.returns.RetourFournisseurDtos.LineRequest;
import com.officine.losto.s7.stocks.returns.RetourFournisseurDtos.LineResponse;
import com.officine.losto.s7.stocks.returns.RetourFournisseurDtos.Request;
import com.officine.losto.s7.stocks.returns.RetourFournisseurDtos.Response;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Retour de marchandises à un fournisseur. Le brouillon n'a aucun effet sur le stock ; la validation
 * sort les quantités du magasin central (par lot) ou du point de vente (par lot) et trace les mouvements.
 */
@Service
public class RetourFournisseurService {

	static final Set<String> MOTIFS = Set.of("PEREMPTION", "DEFAUT", "AUTRE");

	private final RetourFournisseurRepository repo;
	private final ProviderRepo providerRepo;
	private final ProductRepo productRepo;
	private final BatchRepo batchRepo;
	private final MagasinCentralRepository magasinCentralRepository;
	private final PointDeVenteRepository pointDeVenteRepository;
	private final StockCentralRepository stockCentralRepository;
	private final StockPdvRepository stockPdvRepository;
	private final StockPdvLotService pdvLots;
	private final MouvementStockRepository mouvementStockRepository;

	public RetourFournisseurService(
			RetourFournisseurRepository repo,
			ProviderRepo providerRepo,
			ProductRepo productRepo,
			BatchRepo batchRepo,
			MagasinCentralRepository magasinCentralRepository,
			PointDeVenteRepository pointDeVenteRepository,
			StockCentralRepository stockCentralRepository,
			StockPdvRepository stockPdvRepository,
			StockPdvLotService pdvLots,
			MouvementStockRepository mouvementStockRepository) {
		this.repo = repo;
		this.providerRepo = providerRepo;
		this.productRepo = productRepo;
		this.batchRepo = batchRepo;
		this.magasinCentralRepository = magasinCentralRepository;
		this.pointDeVenteRepository = pointDeVenteRepository;
		this.stockCentralRepository = stockCentralRepository;
		this.stockPdvRepository = stockPdvRepository;
		this.pdvLots = pdvLots;
		this.mouvementStockRepository = mouvementStockRepository;
	}

	@Transactional(readOnly = true)
	public List<Response> list() {
		return repo.findAllDetailed().stream().map(this::toResponse).toList();
	}

	@Transactional(readOnly = true)
	public Response get(long id) {
		return toResponse(load(id));
	}

	@Transactional
	public Response create(Request req) {
		LocalDateTime now = LocalDateTime.now();
		RetourFournisseur r = RetourFournisseur.builder()
				.number("RF-" + now.format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")))
				.dateRetour(LocalDate.now())
				.statut(StatutRetourFournisseur.BROUILLON)
				.createdBy(currentUser())
				.lignes(new ArrayList<>())
				.build();
		fill(r, req);
		return toResponse(repo.save(r));
	}

	/** Modification d'un brouillon : en-tête et lignes sont remplacés par ceux de la requête. */
	@Transactional
	public Response update(long id, Request req) {
		RetourFournisseur r = load(id);
		if (r.getStatut() != StatutRetourFournisseur.BROUILLON) {
			throw new IllegalArgumentException("Seul un retour en BROUILLON peut être modifié (statut : " + r.getStatut() + ")");
		}
		r.getLignes().clear();
		fill(r, req);
		return toResponse(repo.save(r));
	}

	/** Renseigne l'en-tête et les lignes (communs à la création et à la modification). */
	private void fill(RetourFournisseur r, Request req) {
		validateSource(req.magasinCentralId(), req.pointDeVenteId());
		String motif = req.motif() == null || req.motif().isBlank() ? "PEREMPTION" : req.motif();
		if (!MOTIFS.contains(motif)) {
			throw new IllegalArgumentException("Motif inconnu : " + motif);
		}
		Provider provider = providerRepo.findById(req.providerId())
				.orElseThrow(() -> new ResourceNotFoundException("Provider", req.providerId()));
		r.setProvider(provider);
		r.setMotif(motif);
		r.setCommentaire(req.commentaire());
		r.setMagasinCentral(req.magasinCentralId() == null ? null
				: magasinCentralRepository.findById(req.magasinCentralId())
						.orElseThrow(() -> new ResourceNotFoundException("MagasinCentral", req.magasinCentralId())));
		r.setPointDeVente(req.pointDeVenteId() == null ? null
				: pointDeVenteRepository.findById(req.pointDeVenteId())
						.orElseThrow(() -> new ResourceNotFoundException("PointDeVente", req.pointDeVenteId())));
		for (LineRequest l : req.lines()) {
			Product product = productRepo.findById(l.productId())
					.orElseThrow(() -> new ResourceNotFoundException("Product", l.productId()));
			Batch batch = batchRepo.findById(l.batchId())
					.orElseThrow(() -> new ResourceNotFoundException("Batch", l.batchId()));
			checkBatchBelongsTo(batch, provider);
			r.getLignes().add(LigneRetourFournisseur.builder()
					.retour(r).product(product).batch(batch).quantity(l.quantity()).unitCost(l.unitCost()).build());
		}
	}

	/** Un lot rattaché à un fournisseur ne peut être retourné qu'à celui-ci. */
	static void checkBatchBelongsTo(Batch batch, Provider provider) {
		if (batch.getProvider() != null && !batch.getProvider().getId().equals(provider.getId())) {
			throw new IllegalArgumentException(
					"Le lot " + label(batch) + " appartient à un autre fournisseur que celui du retour");
		}
	}

	@Transactional
	public Response valider(long id) {
		RetourFournisseur r = load(id);
		if (r.getStatut() != StatutRetourFournisseur.BROUILLON) {
			throw new IllegalArgumentException("Seul un retour en BROUILLON peut être validé (statut : " + r.getStatut() + ")");
		}
		LocalDateTime now = LocalDateTime.now();
		for (LigneRetourFournisseur l : r.getLignes()) {
			if (r.getMagasinCentral() != null) {
				sortirDuCentral(r, l, now);
			} else {
				sortirDuPdv(r, l, now);
			}
		}
		r.setStatut(StatutRetourFournisseur.VALIDE);
		return toResponse(repo.save(r));
	}

	@Transactional
	public Response annuler(long id) {
		RetourFournisseur r = load(id);
		if (r.getStatut() != StatutRetourFournisseur.BROUILLON) {
			throw new IllegalArgumentException("Seul un retour en BROUILLON peut être annulé (statut : " + r.getStatut() + ")");
		}
		r.setStatut(StatutRetourFournisseur.ANNULE);
		return toResponse(repo.save(r));
	}

	@Transactional
	public void delete(long id) {
		RetourFournisseur r = load(id);
		if (r.getStatut() == StatutRetourFournisseur.VALIDE) {
			throw new IllegalArgumentException("Un retour validé ne peut pas être supprimé");
		}
		repo.delete(r);
	}

	// ---------- sorties de stock ----------

	private void sortirDuCentral(RetourFournisseur r, LigneRetourFournisseur l, LocalDateTime now) {
		StockCentral sc = stockCentralRepository
				.findByMagasinCentral_IdAndProduct_IdAndBatch_Id(
						r.getMagasinCentral().getId(), l.getProduct().getId(), l.getBatch().getId())
				.orElseThrow(() -> new IllegalArgumentException(
						"Aucun stock central pour le produit " + l.getProduct().getId() + " lot " + label(l.getBatch())));
		int dispo = nz(sc.getQteDisponible());
		if (l.getQuantity() > dispo) {
			throw new IllegalArgumentException(String.format(
					"Stock central insuffisant produit %s lot %s : disponible=%d, retour=%d",
					l.getProduct().getId(), label(l.getBatch()), dispo, l.getQuantity()));
		}
		sc.setQteDisponible(dispo - l.getQuantity());
		sc.setUpdatedAt(now);
		stockCentralRepository.save(sc);
		mouvement(r, l, r.getMagasinCentral().getSite(), null, now);
	}

	private void sortirDuPdv(RetourFournisseur r, LigneRetourFournisseur l, LocalDateTime now) {
		PointDeVente pdv = r.getPointDeVente();
		StockPdvLot lot = pdvLots.find(pdv.getId(), l.getProduct().getId(), l.getBatch().getId())
				.orElseThrow(() -> new IllegalArgumentException(
						"Aucun stock au point de vente pour le produit " + l.getProduct().getId() + " lot " + label(l.getBatch())));
		pdvLots.debit(lot, l.getQuantity()); // refuse si la quantité dépasse le lot
		StockPdv agg = stockPdvRepository.findByPointDeVente_IdAndProduct_Id(pdv.getId(), l.getProduct().getId())
				.orElseThrow(() -> new IllegalArgumentException("Stock point de vente introuvable"));
		agg.setQteDisponible(Math.max(0, nz(agg.getQteDisponible()) - l.getQuantity()));
		agg.setUpdatedAt(now);
		stockPdvRepository.save(agg);
		mouvement(r, l, pdv.getSite(), pdv, now);
	}

	private void mouvement(RetourFournisseur r, LigneRetourFournisseur l,
			com.officine.losto.entity.Site site, PointDeVente pdv, LocalDateTime now) {
		String comment = "RETOUR fournisseur " + r.getNumber() + " lot " + label(l.getBatch());
		mouvementStockRepository.save(MouvementStock.builder()
				.product(l.getProduct())
				.batch(l.getBatch())
				.typeMouvement(TypeMouvementStock.SORTIE)
				.quantiteAlgebrique(-l.getQuantity())
				.costPrice(l.getUnitCost())
				.referenceType(ReferenceStockType.RETOUR_FOURNISSEUR)
				.referenceId(r.getId())
				.site(site)
				.pointDeVente(pdv)
				.dateMouvement(now)
				.commentaire(comment.length() <= 512 ? comment : comment.substring(0, 512))
				.build());
	}

	// ---------- utilitaires ----------

	static void validateSource(Long magasinCentralId, Long pointDeVenteId) {
		if ((magasinCentralId == null) == (pointDeVenteId == null)) {
			throw new IllegalArgumentException("Indiquer soit un magasin central, soit un point de vente (un seul)");
		}
	}

	private RetourFournisseur load(long id) {
		return repo.findById(id).orElseThrow(() -> new ResourceNotFoundException("RetourFournisseur", id));
	}

	private Response toResponse(RetourFournisseur r) {
		boolean central = r.getMagasinCentral() != null;
		List<LineResponse> lines = new ArrayList<>();
		BigDecimal total = BigDecimal.ZERO;
		for (LigneRetourFournisseur l : r.getLignes()) {
			lines.add(new LineResponse(
					l.getId(), l.getProduct().getId(), productLabel(l.getProduct()),
					l.getBatch().getId(), l.getBatch().getNumber(), l.getBatch().getExpiredDate(),
					l.getQuantity(), l.getUnitCost()));
			if (l.getUnitCost() != null) {
				total = total.add(l.getUnitCost().multiply(BigDecimal.valueOf(l.getQuantity())));
			}
		}
		Provider p = r.getProvider();
		return new Response(
				r.getId(), r.getNumber(), r.getDateRetour(), r.getStatut().name(), r.getMotif(), r.getCommentaire(),
				r.getCreatedBy(), p.getId(),
				p.getDesignation() != null && !p.getDesignation().isBlank() ? p.getDesignation() : p.getCode(),
				central ? "CENTRAL" : "PDV",
				central ? r.getMagasinCentral().getId() : r.getPointDeVente().getId(),
				central ? r.getMagasinCentral().getLibelle() : r.getPointDeVente().getLibelle(),
				total, lines);
	}

	private static String productLabel(Product p) {
		return p.getName() != null && !p.getName().isBlank() ? p.getName() : String.valueOf(p.getId());
	}

	private static String label(Batch b) {
		return b.getNumber() != null && !b.getNumber().isBlank() ? b.getNumber() : "id=" + b.getId();
	}

	private static String currentUser() {
		Authentication a = SecurityContextHolder.getContext().getAuthentication();
		return a == null ? null : a.getName();
	}

	private static int nz(Integer v) {
		return v == null ? 0 : v;
	}
}
