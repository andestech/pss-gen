package pssgen.activity;

import java.util.*;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSPrimaryExpression;
import pssgen.inst.PSSInst;
import pssgen.model.PSSModel;

public abstract class PSSActivity extends PSSModel {

	public PSSActivity() {
		super("");
	}

	public abstract void evalActivity(PSSInst inst);

	public abstract void dump(String indent);

	/**
	 * PSS 3.1 Section 11.3.1.1 a) and 13.4.8: an activity expression is evaluated at its
	 * point in the flow, after the traversals in front of it. Traverses the sub-actions
	 * that the action of inst has recorded so far when one of exprs reads a value; a
	 * literal reads none, so it leaves them unsolved, and with them the order in which
	 * the activity and the sub-actions take their random values.
	 *
	 * @param inst  the instance the activity statement is evaluated in
	 * @param exprs the expressions the statement evaluates next; null ones are absent
	 */
	protected static void flushBefore(PSSInst inst, PSSExpression... exprs) {
		for (PSSExpression e : exprs) {
			if (e != null && !(e instanceof PSSPrimaryExpression)) {
				inst.flushTraversals();
				return;
			}
		}
	}
}
