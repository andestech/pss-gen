package pssgen.expr;

/** The bounds of the items of a domain, for the tests of the packages that build one. */
public final class DomainItems {

	private DomainItems() {
	}

	/** The first bound of a range, or the value of a single value. */
	public static PSSExpression begin(PSSOpenRangeValueExpression item) {
		return item.m_begin;
	}

	/** The second bound of a range; null for a single value. */
	public static PSSExpression end(PSSOpenRangeValueExpression item) {
		return item.m_end;
	}

	/** The bound of an open-ended item, a '&gt;=' or '&lt;=' without a left operand. */
	public static PSSExpression openBound(PSSExpression item) {
		if (item.getClass() == PSSGreaterEqualExpression.class)
			return ((PSSGreaterEqualExpression) item).m_right;
		return ((PSSLessEqualExpression) item).m_right;
	}

	/** The bound in a domain bound node. */
	public static PSSExpression inner(PSSExpression bound) {
		return ((PSSDomainBoundExpression) bound).bound();
	}
}
