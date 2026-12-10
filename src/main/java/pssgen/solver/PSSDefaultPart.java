package pssgen.solver;

import pssgen.inst.PSSInst;

/**
 * The part of a default value constraint on an aggregate attribute that one scalar
 * attribute of the aggregate takes. PSS 3.1 Section 13.1.11 e) makes such a constraint
 * "equivalent to applying the corresponding constraints to all the rand scalar
 * attributes it comprises", so each of these attributes has a default of its own, which
 * another default on it overrides and a default disable constraint removes.
 *
 * The part reads as the whole constraint does (text, location, conditions); it narrows
 * and checks its attribute alone, by the domain that the whole constraint leaves it.
 */
final class PSSDefaultPart extends PSSExpressionConstraint {
	private final PSSExpressionConstraint m_whole;
	private final PSSInst m_attribute;

	/**
	 * @param whole     a default value constraint on an aggregate attribute
	 * @param attribute a scalar attribute that the aggregate comprises
	 */
	PSSDefaultPart(PSSExpressionConstraint whole, PSSInst attribute) {
		super(whole.getExpression());
		setWhere(whole.where());
		m_whole = whole;
		m_attribute = attribute;
	}

	@Override
	public boolean isActive(PSSInst var) {
		return m_whole.isActive(var);
	}

	@Override
	boolean hasConditions() {
		return m_whole.hasConditions();
	}

	@Override
	public boolean callFree() {
		return m_whole.callFree();
	}

	@Override
	boolean refersTo(PSSInst parent_inst, PSSInst search_inst) {
		return search_inst == m_attribute;
	}

	@Override
	public PSSDomainMap deduceDomain(PSSInst var) {
		PSSDomainMap res = new PSSDomainMap();
		PSSDomain domain = m_whole.deduceDomain(var).getMap().get(m_attribute);
		if (domain != null)
			res.add(m_attribute, domain);
		return res;
	}

	/** False also when the whole constraint gives the attribute no value, as a list of another size does. */
	@Override
	public boolean validate(PSSInst var) {
		PSSDomain domain = m_whole.deduceDomain(var).getMap().get(m_attribute);
		return domain != null && domain.InRange(m_attribute.toVal()).toBool();
	}
}
