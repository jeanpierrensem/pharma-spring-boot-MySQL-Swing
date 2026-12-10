package com.officine.losto.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class LockoutPropertiesTest {

	@Test
	void valeursParDefautSiNonConfigure() {
		LockoutProperties p = new LockoutProperties(0, null);
		assertThat(p.maxAttempts()).isEqualTo(3);
		assertThat(p.durationsMinutes()).containsExactly(15, 60, 1440);
	}

	@Test
	void ignoreLesDureesInvalides() {
		LockoutProperties p = new LockoutProperties(5, Arrays.asList(10, null, -3, 0, 30));
		assertThat(p.maxAttempts()).isEqualTo(5);
		assertThat(p.durationsMinutes()).containsExactly(10, 30);
		assertThat(new LockoutProperties(5, List.of(0, -1)).durationsMinutes()).containsExactly(15, 60, 1440);
	}

	@Test
	void ladureeAugmenteAvecLeNombreDeVerrouillagesPuisPlafonne() {
		LockoutProperties p = new LockoutProperties(3, List.of(15, 60, 1440));
		assertThat(p.durationMinutesFor(1)).isEqualTo(15);
		assertThat(p.durationMinutesFor(2)).isEqualTo(60);
		assertThat(p.durationMinutesFor(3)).isEqualTo(1440);
		assertThat(p.durationMinutesFor(9)).isEqualTo(1440);
		assertThat(p.durationMinutesFor(0)).isEqualTo(15);
	}
}
