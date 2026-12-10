package com.officine.losto.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.officine.losto.config.LockoutProperties;
import com.officine.losto.entity.AppUser;
import com.officine.losto.model.UserRepo;
import com.officine.losto.s1.organisation.exception.ResourceNotFoundException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AccountLockoutServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

	private UserRepo userRepo;
	private AccountLockoutService service;
	private AppUser user;

	@BeforeEach
	void setUp() {
		userRepo = mock(UserRepo.class);
		service = new AccountLockoutService(userRepo, new LockoutProperties(3, List.of(15, 60, 1440)));
		user = AppUser.builder().login("jean").build();
		when(userRepo.findByLoginForUpdate("jean")).thenReturn(Optional.of(user));
		when(userRepo.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));
	}

	@Test
	void lesDeuxPremiersEchecsIncremententLeCompteurSansVerrouiller() {
		assertThat(service.registerFailure("jean", NOW)).isEmpty();
		assertThat(service.registerFailure("jean", NOW)).isEmpty();
		assertThat(user.getFailedLoginAttempts()).isEqualTo(2);
		assertThat(user.getLockedUntil()).isNull();
	}

	@Test
	void letroisiemeEchecVerrouilleQuinzeMinutes() {
		service.registerFailure("jean", NOW);
		service.registerFailure("jean", NOW);
		Optional<Long> seconds = service.registerFailure("jean", NOW);

		assertThat(seconds).contains(900L);
		assertThat(user.getLockedUntil()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
		assertThat(user.getLockCount()).isEqualTo(1);
		assertThat(user.getFailedLoginAttempts()).isZero();
	}

	@Test
	void leDeuxiemeVerrouillageDureUneHeureEtLeTroisiemeVingtQuatre() {
		user.setLockCount(1);
		user.setFailedLoginAttempts(2);
		assertThat(service.registerFailure("jean", NOW)).contains(3600L);

		user.setLockedUntil(null);
		user.setFailedLoginAttempts(2);
		assertThat(service.registerFailure("jean", NOW)).contains(86400L);

		user.setLockedUntil(null);
		user.setFailedLoginAttempts(2);
		assertThat(service.registerFailure("jean", NOW)).contains(86400L);
	}

	@Test
	void unEchecSurCompteDejaVerrouilleNeModifiePasLeCompteur() {
		user.setLockedUntil(NOW.plusSeconds(600));
		user.setFailedLoginAttempts(0);

		assertThat(service.registerFailure("jean", NOW)).contains(600L);
		assertThat(user.getFailedLoginAttempts()).isZero();
		verify(userRepo, never()).save(any());
	}

	@Test
	void loginInconnuNeFaitRien() {
		when(userRepo.findByLoginForUpdate("fantome")).thenReturn(Optional.empty());
		assertThat(service.registerFailure("fantome", NOW)).isEmpty();
		verify(userRepo, never()).save(any());
	}

	@Test
	void leLoginEstNormaliseAvantLaRecherche() {
		when(userRepo.findByLoginForUpdate(LoginNormalizer.normalize("  JEAN "))).thenReturn(Optional.of(user));
		service.registerFailure("  JEAN ", NOW);
		assertThat(user.getFailedLoginAttempts()).isEqualTo(1);
	}

	@Test
	void remainingLockSecondsRenvoieLeTempsRestantPendantLeVerrou() {
		user.setLockedUntil(NOW.plusSeconds(90));
		assertThat(service.remainingLockSeconds(user, NOW)).isEqualTo(90L);
		verify(userRepo, never()).save(any());
	}

	@Test
	void unVerrouExpireEstLeveEtLeCompteurRepartDeZero() {
		user.setLockedUntil(NOW.minusSeconds(1));
		user.setFailedLoginAttempts(2);

		assertThat(service.remainingLockSeconds(user, NOW)).isZero();
		assertThat(user.getLockedUntil()).isNull();
		assertThat(user.getFailedLoginAttempts()).isZero();
		verify(userRepo).save(user);
	}

	@Test
	void unCompteSansVerrouNeDeclenchePasDEcriture() {
		assertThat(service.remainingLockSeconds(user, NOW)).isZero();
		verify(userRepo, never()).save(any());
	}

	@Test
	void uneConnexionReussieRemetToutAZero() {
		user.setFailedLoginAttempts(2);
		user.setLockCount(2);
		service.registerSuccess(user);

		assertThat(user.getFailedLoginAttempts()).isZero();
		assertThat(user.getLockCount()).isZero();
		assertThat(user.getLockedUntil()).isNull();
		verify(userRepo).save(user);
	}

	@Test
	void uneConnexionReussieSurCompteProprePasDEcriture() {
		service.registerSuccess(user);
		verify(userRepo, never()).save(any());
	}

	@Test
	void leDeblocageAdministrateurLeveLeVerrouEtRemetLEscaladeAZero() {
		user.setLockedUntil(NOW.plusSeconds(600));
		user.setLockCount(2);
		user.setFailedLoginAttempts(1);
		when(userRepo.findById(7L)).thenReturn(Optional.of(user));

		AppUser result = service.unlock(7L);

		assertThat(result.getLockedUntil()).isNull();
		assertThat(result.getLockCount()).isZero();
		assertThat(result.getFailedLoginAttempts()).isZero();
	}

	@Test
	void leDeblocageDUnUtilisateurInconnuEchoue() {
		when(userRepo.findById(99L)).thenReturn(Optional.empty());
		assertThatThrownBy(() -> service.unlock(99L)).isInstanceOf(ResourceNotFoundException.class);
	}
}
