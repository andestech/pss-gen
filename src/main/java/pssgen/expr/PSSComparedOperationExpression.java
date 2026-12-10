package pssgen.expr;

import java.util.ArrayList;

import pssgen.inst.PSSComponentRefInst;
import pssgen.inst.PSSInst;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSVal;

/**
 * An operator between a comparison and an operand that the comparison has placed
 * (PSSComparisonContext): the operator is evaluated at the type of the comparison (PSS 3.1
 * Table 22), so under an unsigned type its result has the bits of that type only. With the
 * rand bit[8] g and the bit[8] x of value 5, g == x + 8'shFF is 255 + 5 in 8 bits, 4, and
 * g == -8'sh80 is 128. eval gives the result of the operator on unbounded integers, taken
 * modulo 2^N for an unsigned comparison of N bits; under a signed comparison it gives the
 * result as it is. Every other question about the node is the question about the operator.
 */
public final class PSSComparedOperationExpression extends PSSExpression {

	/** the operator, built on the placed operand */
	final PSSExpression m_operation;

	private final PSSComparisonContext m_context;

	PSSComparedOperationExpression(PSSExpression operation, PSSComparisonContext context) {
		m_operation = operation;
		m_context = context;
	}

	/**
	 * True when the comparison is unsigned in scope, where eval may differ from the result
	 * of the operator.
	 */
	boolean unsigned(PSSInst scope) {
		return m_context.unsigned(scope);
	}

	@Override
	public PSSVal eval(PSSInst var) {
		PSSVal v = m_operation.eval(var);
		return v instanceof PSSIntVal ? m_context.result(var, (PSSIntVal) v) : v;
	}

	@Override
	public PSSExprType selfType(PSSInst scope) {
		return m_operation.selfType(scope);
	}

	@Override
	public PSSVal evalAt(PSSInst scope, PSSExprType p) {
		return m_operation.evalAt(scope, p);
	}

	@Override
	public boolean isRandomable(PSSInst var) {
		return m_operation.isRandomable(var);
	}

	@Override
	public ArrayList<PSSInst> getInsts(PSSInst var) {
		return m_operation.getInsts(var);
	}

	@Override
	public PSSInst getInst(PSSInst var) {
		return m_operation.getInst(var);
	}

	@Override
	public String bareName() {
		return m_operation.bareName();
	}

	@Override
	public PSSInst plainInst(PSSInst var) {
		return m_operation.plainInst(var);
	}

	@Override
	public int[] partSelect(PSSInst var) {
		return m_operation.partSelect(var);
	}

	@Override
	public PSSInst fieldInst(PSSInst var) {
		return m_operation.fieldInst(var);
	}

	@Override
	public PSSComponentRefInst compOperand(PSSInst var) {
		return m_operation.compOperand(var);
	}

	@Override
	public String where() {
		return m_operation.where();
	}

	@Override
	public String getText() {
		return m_operation.getText();
	}
}
