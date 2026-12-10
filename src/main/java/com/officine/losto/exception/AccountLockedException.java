package com.officine.losto.exception;

import lombok.Getter;

import java.time.Instant;

/** Compte verrouillé après trop d'échecs de connexion (HTTP 423, en-tête Retry-After). */
@Getter
public class AccountLockedException extends RuntimeException {

	private final Instant lockedUntil;
	private final long retryAfterSeconds;

	public AccountLockedException(Instant lockedUntil, long retryAfterSeconds) {
		super("Compte verrouillé suite à des tentatives de connexion échouées. Réessayez dans "
				+ minutes(retryAfterSeconds) + " minute(s).");
		this.lockedUntil = lockedUntil;
		this.retryAfterSeconds = retryAfterSeconds;
	}

	/** Arrondi à la minute supérieure : on n'annonce jamais « 0 minute » alors que le verrou court encore. */
	static long minutes(long seconds) {
		return Math.max(1, (seconds + 59) / 60);
	}
}
