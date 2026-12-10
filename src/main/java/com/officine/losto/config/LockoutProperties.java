package com.officine.losto.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Politique de verrouillage de compte après des échecs de connexion consécutifs.
 *
 * @param maxAttempts      échecs consécutifs avant verrouillage (3 par défaut)
 * @param durationsMinutes durée du 1er, 2e, 3e… verrouillage ; la dernière valeur s'applique ensuite
 *                         (15, 60, 1440 minutes par défaut)
 */
@ConfigurationProperties(prefix = "officine.security.lockout")
public record LockoutProperties(int maxAttempts, List<Integer> durationsMinutes) {

	public LockoutProperties {
		if (maxAttempts <= 0) {
			maxAttempts = 3;
		}
		durationsMinutes = durationsMinutes == null || durationsMinutes.isEmpty()
				? List.of(15, 60, 1440)
				: durationsMinutes.stream().filter(m -> m != null && m > 0).toList();
		if (durationsMinutes.isEmpty()) {
			durationsMinutes = List.of(15, 60, 1440);
		}
	}

	/** Durée en minutes du {@code lockCount}-ième verrouillage (à partir de 1). */
	public int durationMinutesFor(int lockCount) {
		int index = Math.min(Math.max(lockCount, 1), durationsMinutes.size()) - 1;
		return durationsMinutes.get(index);
	}
}
