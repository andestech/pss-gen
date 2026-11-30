package pssgen.expr;

import java.util.ArrayList;
import java.util.List;

import pssgen.inst.PSSInst;

/** A comparison 'left op right' of a constraint, as the propagating solver reads it. */
public final class PSSRelation {

	public enum Op {
		EQ("=="), NE("!="), LT("<"), LE("<="), GT(">"), GE(">="), IN("in");

		private final String m_token;

		Op(String token) {
			m_token = token;
		}

		/** Returns the operator as it is written in PSS. */
		public String getToken() {
			return m_token;
		}
	}

	public final Op op;
	public final PSSExpression left;
	public final PSSExpression right;

	PSSRelation(Op op, PSSExpression left, PSSExpression right) {
		this.op = op;
		this.left = left;
		this.right = right;
	}

	/**
	 * Returns the expressions that e requires: e itself, or both sides of each '&&',
	 * recursively.
	 */
	public static List<PSSExpression> required(PSSExpression e) {
		List<PSSExpression> res = new ArrayList<PSSExpression>();
		collect(e, true, res);
		return res;
	}

	/**
	 * Returns the expressions of which e requires one: both sides of each '||',
	 * recursively. Null when e is no '||'.
	 */
	public static List<PSSExpression> alternatives(PSSExpression e) {
		if (!(e instanceof PSSLogicalOrExpression))
			return null;
		List<PSSExpression> res = new ArrayList<PSSExpression>();
		collect(e, false, res);
		return res;
	}

	/**
	 * Returns the comparison that e is, or null: for an expression that is not a
	 * comparison, or an open range comparison missing its left side.
	 */
	public static PSSRelation of(PSSExpression e) {
		PSSRelation r = e.relation();
		return r != null && r.left != null && r.right != null ? r : null;
	}

	/**
	 * Returns the comparison that e is, or the one that is true exactly when e is (see
	 * PSSExpression.asComparison), or null for an expression with neither.
	 *
	 * @param scope the instance the paths of e are resolved from
	 */
	public static PSSRelation of(PSSExpression e, PSSInst scope) {
		if (e.relation() != null)
			return of(e);
		PSSExpression comparison = e.asComparison(scope);
		return comparison != null ? of(comparison) : null;
	}

	private static void collect(PSSExpression e, boolean and, List<PSSExpression> res) {
		if (and && e instanceof PSSLogicalAndExpression) {
			collect(((PSSLogicalAndExpression) e).m_left, and, res);
			collect(((PSSLogicalAndExpression) e).m_right, and, res);
		} else if (!and && e instanceof PSSLogicalOrExpression) {
			collect(((PSSLogicalOrExpression) e).m_left, and, res);
			collect(((PSSLogicalOrExpression) e).m_right, and, res);
		} else {
			res.add(e);
		}
	}
}
