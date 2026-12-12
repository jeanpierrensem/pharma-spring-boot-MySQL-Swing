package com.officine.losto.s5.reappro.suggest;

/**
 * Saisonnalité simple : on compare, pour le même produit, ce qui s'est vendu l'an dernier pendant la
 * période qui nous attend à ce qui s'est vendu l'an dernier pendant la période équivalente à
 * l'historique récent. Le rapport des rythmes journaliers donne un coefficient : 1,4 signifie
 * « à cette époque de l'année, ce produit se vend 40 % de plus que ces derniers mois ».
 */
final class SeasonalityEstimator {

	/** 52 semaines : on retrouve le même jour de la semaine. */
	static final int YEAR_SHIFT_DAYS = 364;

	private SeasonalityEstimator() {
	}

	/**
	 * @param minUnits  unités minimum vendues l'an dernier sur la période de référence ; en dessous, la donnée est
	 *                  trop faible pour en tirer un coefficient
	 * @param minFactor plancher du coefficient
	 * @param maxFactor plafond du coefficient
	 * @param weight    confiance accordée à la saisonnalité : 0 = ignorée, 1 = appliquée en entier
	 */
	record Config(boolean enabled, int minUnits, double minFactor, double maxFactor, double weight) {
	}

	/**
	 * @param lastYear   ventes quotidiennes de l'an dernier : les {@code histLen} premiers jours correspondent à la
	 *                   période d'historique récent, les {@code futureLen} suivants à la période à venir
	 * @return le coefficient, ou null si l'an dernier ne permet pas de conclure
	 */
	static Double factor(int[] lastYear, int histLen, int futureLen, Config c) {
		if (!c.enabled() || histLen <= 0 || futureLen <= 0 || lastYear == null || lastYear.length < histLen + futureLen) {
			return null;
		}
		long sumHist = 0;
		for (int i = 0; i < histLen; i++) {
			sumHist += lastYear[i];
		}
		long sumFuture = 0;
		for (int i = histLen; i < histLen + futureLen; i++) {
			sumFuture += lastYear[i];
		}
		if (sumHist < c.minUnits()) {
			return null;
		}
		double raw = ((double) sumFuture / futureLen) / ((double) sumHist / histLen);
		double clamped = Math.max(c.minFactor(), Math.min(c.maxFactor(), raw));
		double weighted = 1.0 + c.weight() * (clamped - 1.0);
		return Math.round(weighted * 100.0) / 100.0;
	}
}
