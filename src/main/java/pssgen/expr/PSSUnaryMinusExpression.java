package pssgen.expr;

import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

public class PSSUnaryMinusExpression extends PSSExpression {

	PSSExpression	m_exp;

	public PSSUnaryMinusExpression(PSSExpression exp) {
		m_exp = exp;
	}

	@Override
	public boolean isRandomable (PSSInst var) {
		return m_exp.isRandomable(var);
	}

	public PSSVal eval(PSSInst var) {
		PSSVal val = m_exp.eval(var);

		return val.UnaryMinus();
	}

	/** PSS 3.1 Table 22: the type of the operand, when it is an integer type. */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		PSSExprType t = m_exp.selfType(scope);
		return t.isInt() ? t : PSSExprType.NONE;
	}

	/** The operand at p, negated at p; eval when this or p is not an integer type. */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		if (!p.isInt() || !selfType(scope).isInt())
			return eval(scope);
		PSSVal v = m_exp.evalAt(scope, p);
		PSSIntVal res = PSSTypedArith.negate(v, p);
		PSSTyped.reportWrap(scope, () -> PSSExpression.writtenText(this),
				PSSTypedArith.wrap(v.toBigInteger(), p).negate(), res, p);
		return res;
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_exp.getInsts(var));
		return ret;
	}

	public String getText() {
		return "-" + m_exp.getText();
	}
}
