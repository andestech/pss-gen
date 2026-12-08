package pssgen.expr;

import java.util.ArrayList;

import pssgen.inst.PSSInst;
import pssgen.model.PSSModel;
import pssgen.solver.PSSDomainMap;
import pssgen.util.PSSMessage;
import pssgen.value.PSSBoolVal;
import pssgen.value.PSSVal;

/**
 * The conditional operator 'cond ? a : b' (PSS 3.1 Section 8.5.8): the value of a when
 * cond is true and of b when it is false; the operand that is not chosen is not
 * evaluated.
 */
public class PSSConditionalExpression extends PSSExpression {

	PSSExpression	m_cond;
	PSSExpression	m_then;
	PSSExpression	m_else;

	/** "file:line:col: " of the expression as written, or "" */
	private final transient String m_where;

	/**
	 * @param cond      the cond_predicate
	 * @param then_expr the operand chosen when cond is true
	 * @param else_expr the operand chosen when cond is false
	 * @param where     "file:line:col: " of the expression, or ""
	 */
	public PSSConditionalExpression(PSSExpression cond, PSSExpression then_expr, PSSExpression else_expr,
			String where) {
		m_cond = cond;
		m_then = then_expr;
		m_else = else_expr;
		m_where = where == null ? "" : where;
	}

	/**
	 * The type of the second operand, else of the third (PSS 3.1 Section 8.4.3): the arm
	 * that names a field gives its type to the other operand of a comparison.
	 */
	@Override
	PSSModel expectedType(PSSInst scope) {
		PSSModel t = m_then.expectedType(scope);
		return t != null ? t : m_else.expectedType(scope);
	}

	@Override
	public boolean isRandomable(PSSInst var) {
		return m_cond.isRandomable(var) || m_then.isRandomable(var) || m_else.isRandomable(var);
	}

	/**
	 * The operand that the value cond of the cond_predicate chooses. PSS 3.1 Section
	 * 8.5.8: "The first operand (the cond_predicate) shall be of Boolean type."
	 */
	private PSSExpression chosen(PSSVal cond) {
		if (!(cond instanceof PSSBoolVal))
			PSSMessage.Error("PSS 3.1 Section 8.5.8", m_where + "the condition '" + m_cond.getText()
					+ "' of a conditional operator shall be of type bool");
		return cond.toBool() ? m_then : m_else;
	}

	@Override
	public PSSVal eval(PSSInst var) {
		return chosen(m_cond.eval(var)).eval(var);
	}

	/**
	 * A constraint 'cond ? a : b' is the constraint a or b that cond chooses when cond
	 * reads no rand field. With a rand field in cond the choice follows from the values
	 * drawn, so nothing is narrowed and the evaluation of the constraint decides on
	 * them.
	 */
	@Override
	public PSSDomainMap deduceDomain(PSSInst var) {
		if (m_cond.isRandomable(var))
			return null;
		return chosen(m_cond.eval(var)).deduceDomain(var);
	}

	/** PSS 3.1 Table 22: the larger type of the second and third operands. */
	@Override
	public PSSExprType selfType(PSSInst scope) {
		return PSSExprType.conditional(m_then.selfType(scope), m_else.selfType(scope));
	}

	/**
	 * The cond_predicate as a self-determined expression, then the chosen operand at p
	 * (PSS 3.1 Table 22), of which the bits of the value that the context reads are read;
	 * the other operand is neither evaluated nor typed.
	 */
	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		int bits = PSSTyped.readBits(this);
		m_unbounded = null;
		PSSExpression e = chosen(PSSTyped.value(m_cond, scope));
		PSSVal v = PSSTyped.evalReading(e, scope, p, bits);
		PSSTyped.reportZeroExtended(scope, () -> PSSExpression.writtenText(this), e, v, p, bits);
		m_unbounded = PSSTyped.unbounded(e.m_unbounded, e, scope, v, p);
		return v;
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		var ret = new ArrayList<PSSInst>();
		ret.addAll(m_cond.getInsts(var));
		ret.addAll(m_then.getInsts(var));
		ret.addAll(m_else.getInsts(var));
		return ret;
	}

	@Override
	public String where() {
		return m_where;
	}

	@Override
	public String getText() {
		return m_cond.getText() + "?" + m_then.getText() + ":" + m_else.getText();
	}
}
