package pssgen.solver;

import java.util.*;

import pssgen.inst.PSSInst;
import pssgen.model.PSSModel;

public abstract class PSSConstraint extends PSSModel {

	public PSSConstraint() {
		super("");
	}

	public abstract PSSDomainMap deduceDomain(PSSInst var);

	public abstract boolean validate(PSSInst var);

	/**
	 * True when an evaluation of this constraint runs no code that may write: every
	 * expression in it is one that PSSPathReads.paths walks, which rejects a function or
	 * method call. False for a constraint of a kind that does not tell.
	 *
	 * @return whether the constraint calls nothing
	 */
	public boolean callFree() {
		return false;
	}

	/** Whether x is absent or calls nothing (see {@link #callFree()}). */
	static boolean callFree(pssgen.expr.PSSExpression x) {
		return x == null || pssgen.expr.PSSPathReads.paths(x) != null;
	}

	/** Whether every constraint of list calls nothing (see {@link #callFree()}). */
	static boolean callFree(List<PSSConstraint> list) {
		for (PSSConstraint c : list) {
			if (!c.callFree())
				return false;
		}
		return true;
	}

	/**
	 * Evaluates this constraint for values that are rejected already, to find a path
	 * that they cannot resolve: as validate(), except that a constraint with a body
	 * evaluates every constraint of the body that applies, also those after one that
	 * does not hold. Leaves rejecting() as the last validate() set it.
	 *
	 * @throws RuntimeException an exception of the evaluation, as validate() throws it; of
	 *                          the exceptions of a body, only the first
	 *                          PSSException.failedDraw, the others being left to a draw
	 *                          that reaches them
	 */
	void probe(PSSInst var) {
		validate(var);
	}

	/** "file:line:col: " of the constraint as written, or "" when it has none */
	private transient String m_where = "";

	/**
	 * The first names of the reference paths of a member constraint, 'this' left out,
	 * each with whether every such path reads its comp next, as 'h' of 'h.comp == ...'
	 * (see PSSHandleComp); empty for other constraints.
	 */
	private transient Map<String, Boolean> m_heads = Collections.emptyMap();

	/**
	 * Sets the first names of the reference paths of this member constraint.
	 *
	 * @param heads each first name, with whether every path from it reads its comp next
	 */
	public void setHeads(Map<String, Boolean> heads) {
		m_heads = heads;
	}

	/** @return the first names of the reference paths of this member constraint (see setHeads) */
	public Map<String, Boolean> heads() {
		return m_heads == null ? Collections.emptyMap() : m_heads;
	}

	/**
	 * Sets the location of this constraint, which a message that names it gives.
	 *
	 * @param where "file:line:col: " of the constraint, or "" for one parsed from no file
	 */
	public void setWhere(String where) {
		m_where = where;
	}

	/** @return "file:line:col: " of the constraint as written, or "" when it has none */
	public String where() {
		return m_where == null ? "" : m_where;
	}

	/**
	 * The constraint that a message names after validate() returned false or failed:
	 * this one, or for a constraint with a body the constraint of the body that the
	 * last validate() found not to hold.
	 *
	 * @return the constraint
	 */
	PSSConstraint rejecting() {
		return this;
	}

	/**
	 * Returns true if this constraint refers to search_inst, resolving its names from
	 * parent_inst. Only an expression constraint is searched: the branches of an if
	 * constraint and the body of a foreach constraint are not.
	 */
	boolean refersTo(PSSInst parent_inst, PSSInst search_inst) {
		return false;
	}

}
