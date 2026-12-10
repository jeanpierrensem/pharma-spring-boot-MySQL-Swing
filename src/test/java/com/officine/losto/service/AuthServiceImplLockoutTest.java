package com.officine.losto.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.officine.losto.config.JwtProperties;
import com.officine.losto.dto.auth.LoginRequestDto;
import com.officine.losto.dto.mapper.DtoMapper;
import com.officine.losto.entity.AppUser;
import com.officine.losto.entity.AuthAuditLog;
import com.officine.losto.exception.AccountLockedException;
import com.officine.losto.model.AuthAuditLogRepo;
import com.officine.losto.model.GroupRepo;
import com.officine.losto.model.RefreshTokenRepo;
import com.officine.losto.model.UserRepo;
import com.officine.losto.security.AccountLockoutService;
import com.officine.losto.security.JwtService;
import com.officine.losto.security.LoginRateLimiter;
import com.officine.losto.security.menu.MenuPermissionService;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceImplLockoutTest {

	private UserRepo userRepo;
	private AuthAuditLogRepo auditRepo;
	private AuthenticationManager authenticationManager;
	private LoginRateLimiter rateLimiter;
	private AccountLockoutService lockoutService;
	private AuthServiceImpl service;

	private final LoginRequestDto request = LoginRequestDto.builder().username("jean").password("x").build();

	@BeforeEach
	void setUp() {
		userRepo = mock(UserRepo.class);
		auditRepo = mock(AuthAuditLogRepo.class);
		authenticationManager = mock(AuthenticationManager.class);
		rateLimiter = mock(LoginRateLimiter.class);
		lockoutService = mock(AccountLockoutService.class);
		service = new AuthServiceImpl(userRepo, mock(GroupRepo.class), mock(RefreshTokenRepo.class), auditRepo,
				mock(PasswordEncoder.class), authenticationManager, mock(JwtService.class), mock(JwtProperties.class),
				rateLimiter, lockoutService, mock(DtoMapper.class), mock(MenuPermissionService.class));
	}

	@Test
	void uncompteVerrouilleEstRefuseSansTenterLAuthentification() {
		AppUser user = AppUser.builder().login("jean").lockedUntil(Instant.now().plusSeconds(600)).build();
		when(userRepo.findOptionalByLogin("jean")).thenReturn(Optional.of(user));
		when(lockoutService.remainingLockSeconds(any(AppUser.class), any(Instant.class))).thenReturn(600L);

		assertThatThrownBy(() -> service.login(request, "10.0.0.1"))
				.isInstanceOfSatisfying(AccountLockedException.class, e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(600L));

		verify(authenticationManager, never()).authenticate(any());
		verify(lockoutService, never()).registerFailure(anyString(), any());
	}

	@Test
	void unEchecSousLeSeuilRenvoieLesIdentifiantsIncorrectsSansVerrou() {
		AppUser user = AppUser.builder().login("jean").build();
		when(userRepo.findOptionalByLogin("jean")).thenReturn(Optional.of(user));
		when(lockoutService.remainingLockSeconds(any(AppUser.class), any(Instant.class))).thenReturn(0L);
		when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("bad"));
		when(lockoutService.registerFailure(eq("jean"), any(Instant.class))).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.login(request, "10.0.0.1"))
				.isInstanceOf(BadCredentialsException.class)
				.hasMessage("Login ou mot de passe incorrect");

		verify(rateLimiter).recordFailure("jean|10.0.0.1");
	}

	@Test
	void leEchecQuiAtteintLeSeuilRenvoieUnCompteVerrouilleEtEstAudite() {
		AppUser user = AppUser.builder().login("jean").build();
		when(userRepo.findOptionalByLogin("jean")).thenReturn(Optional.of(user));
		when(lockoutService.remainingLockSeconds(any(AppUser.class), any(Instant.class))).thenReturn(0L);
		when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("bad"));
		when(lockoutService.registerFailure(eq("jean"), any(Instant.class))).thenReturn(Optional.of(900L));

		assertThatThrownBy(() -> service.login(request, "10.0.0.1"))
				.isInstanceOfSatisfying(AccountLockedException.class, e -> assertThat(e.getRetryAfterSeconds()).isEqualTo(900L));

		ArgumentCaptor<AuthAuditLog> audit = ArgumentCaptor.forClass(AuthAuditLog.class);
		verify(auditRepo, org.mockito.Mockito.atLeastOnce()).save(audit.capture());
		assertThat(audit.getAllValues()).extracting(AuthAuditLog::getAction).contains("LOGIN_FAILURE", "ACCOUNT_LOCKED");
	}

	@Test
	void unLoginInconnuNeCompteQueDansLeLimiteurEtResteGenerique() {
		when(userRepo.findOptionalByLogin("jean")).thenReturn(Optional.empty());
		when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("bad"));
		when(lockoutService.registerFailure(eq("jean"), any(Instant.class))).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.login(request, "10.0.0.1")).isInstanceOf(BadCredentialsException.class);
		verify(lockoutService, never()).remainingLockSeconds(any(), any());
	}
}
