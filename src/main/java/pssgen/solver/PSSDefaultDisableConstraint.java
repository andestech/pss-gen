package pssgen.solver;

import pssgen.expr.PSSExpression;
import pssgen.inst.PSSInst;

/**
 * PSS 3.1 Section 13.1.11 b): a default disable constraint, the directive that
 * removes the default constraints on an attribute. It constrains no value itself,
 * so it narrows no domain and always holds; PSSSolver applies it when it selects
 * the default constraints in effect.
 */
public class PSSDefaultDisableConstraint extends PSSExpressionConstraint {

	/**
	 * @param attribute the hierarchical_id of the attribute whose defaults are removed
	 */
	public PSSDefaultDisableConstraint(PSSExpression attribute) {
		super(attribute);
	}

	/** @return the attribute whose defaults are removed */
	@Override
	public PSSExpression attribute() {
		return getExpression();
	}

	@Override
	boolean refersTo(PSSInst parent_inst, PSSInst search_inst) {
		return false;
	}

	@Override
	public PSSDomainMap deduceDomain(PSSInst var) {
		return null;
	}

	@Override
	public boolean validate(PSSInst var) {
		return true;
	}

	@Override
	public String getText() {
		return "default disable " + getExpression().getText();
	}

	@Override
	public void dump(String indent) {
		System.out.println(indent + getText());
	}
}
