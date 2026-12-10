package com.officine.losto.security;

import com.officine.losto.config.LockoutProperties;
import com.officine.losto.entity.AppUser;
import com.officine.losto.model.UserRepo;
import com.officine.losto.s1.organisation.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Verrouillage de compte : après {@code max-attempts} échecs consécutifs, le compte est verrouillé pour une durée
 * croissante (15 min, 1 h, 24 h par défaut). Le compteur est persisté sur l'utilisateur (MySQL) : il vaut pour toutes
 * les IP et survit aux redémarrages. Un administrateur peut lever le verrou ({@link #unlock(long)}).
 *
 * <p>Toutes les méthodes s'exécutent dans la transaction de l'appelant ({@code AuthServiceImpl.login} déclare
 * {@code noRollbackFor} pour que les compteurs soient bien validés malgré l'exception renvoyée au client).
 */
@Service
public class AccountLockoutService {

	private final UserRepo userRepo;
	private final LockoutProperties properties;

	public AccountLockoutService(UserRepo userRepo, LockoutProperties properties) {
		this.userRepo = userRepo;
		this.properties = properties;
	}

	/**
	 * Secondes restantes de verrouillage (0 si le compte n'est pas verrouillé). Un verrou expiré est levé et le
	 * compteur d'échecs repart de zéro.
	 */
	@Transactional
	public long remainingLockSeconds(AppUser user, Instant now) {
		Instant until = user.getLockedUntil();
		if (until == null) {
			return 0;
		}
		if (until.isAfter(now)) {
			return secondsUntil(now, until);
		}
		user.setLockedUntil(null);
		user.setFailedLoginAttempts(0);
		userRepo.save(user);
		return 0;
	}

	/**
	 * Enregistre un échec de connexion pour ce login (sans effet si le login est inconnu).
	 *
	 * @return les secondes de verrouillage si CET échec verrouille le compte, vide sinon
	 */
	@Transactional
	public Optional<Long> registerFailure(String login, Instant now) {
		Optional<AppUser> found = userRepo.findByLoginForUpdate(LoginNormalizer.normalize(login));
		if (found.isEmpty()) {
			return Optional.empty();
		}
		AppUser user = found.get();
		if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(now)) {
			return Optional.of(secondsUntil(now, user.getLockedUntil()));
		}
		int attempts = nz(user.getFailedLoginAttempts()) + 1;
		if (attempts < properties.maxAttempts()) {
			user.setFailedLoginAttempts(attempts);
			userRepo.save(user);
			return Optional.empty();
		}
		int lockCount = nz(user.getLockCount()) + 1;
		Instant until = now.plus(Duration.ofMinutes(properties.durationMinutesFor(lockCount)));
		user.setLockCount(lockCount);
		user.setLockedUntil(until);
		user.setFailedLoginAttempts(0);
		userRepo.save(user);
		return Optional.of(secondsUntil(now, until));
	}

	/** Connexion réussie : remise à zéro des compteurs. */
	@Transactional
	public void registerSuccess(AppUser user) {
		if (nz(user.getFailedLoginAttempts()) != 0 || nz(user.getLockCount()) != 0 || user.getLockedUntil() != null) {
			user.setFailedLoginAttempts(0);
			user.setLockCount(0);
			user.setLockedUntil(null);
			userRepo.save(user);
		}
	}

	/** Déblocage par un administrateur : remet aussi à zéro l'escalade des durées. */
	@Transactional
	public AppUser unlock(long userId) {
		AppUser user = userRepo.findById(userId)
				.orElseThrow(() -> new ResourceNotFoundException("Utilisateur", userId));
		user.setFailedLoginAttempts(0);
		user.setLockCount(0);
		user.setLockedUntil(null);
		return userRepo.save(user);
	}

	private static long secondsUntil(Instant now, Instant until) {
		long ms = Duration.between(now, until).toMillis();
		return Math.max(1, (ms + 999) / 1000);
	}

	private static int nz(Integer v) {
		return v == null ? 0 : v;
	}
}
