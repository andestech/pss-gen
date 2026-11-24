package pssgen.expr;

import pssgen.inst.PSSInst;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;


public class PSSPrimaryExpression extends PSSExpression {

	PSSVal		m_val;

	public PSSPrimaryExpression(PSSVal val) {
		m_val = val;
	}

	@Override
	public boolean isRandomable (PSSInst var) {
		return false;
	}

	public PSSVal eval(PSSInst var) {
		return m_val;
	}

	/**
	 * PSS 3.1 Table 21: an integer literal has the type of its model, a Boolean literal
	 * bool; any other value, such as a string, is NONE.
	 */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		if (m_val instanceof PSSIntVal)
			return PSSExprType.forModel(m_val.getTypeModel());
		if (m_val instanceof PSSBoolVal)
			return PSSExprType.BOOL;
		return PSSExprType.NONE;
	}

	/** The value converted to p as an operand of the literal's type. */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return PSSTyped.convert(m_val, selfType(scope), p);
	}

	public String getText() {
		return m_val.getText();
	}
}
