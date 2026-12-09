package pssgen.activity;

import java.util.*;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSPathReads;
import pssgen.expr.PSSPrimaryExpression;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSComponentInst;
import pssgen.inst.PSSEnumItemInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSRefInst;
import pssgen.inst.PSSStaticConstInst;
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
	 * that the action of inst has recorded so far when one of exprs may read a value
	 * that their solves give or change. A literal reads none. Nor does an expression that
	 * reads only fields of the action of inst, the index of a repeat, the iterator of a
	 * foreach, enum items and static constants, while every sub-action recorded in front
	 * of it is inert (PSSTraversalList.pendingIsInert): such a solve writes nothing
	 * outside the sub-action. The sub-actions are then solved after the statement, with
	 * the sub-actions that it records in the scenario, so that their solves take the
	 * defaults of these into account as Section 13.4.9 asks.
	 *
	 * @param inst  the instance the activity statement is evaluated in
	 * @param exprs the expressions the statement evaluates next; null ones are absent
	 */
	protected static void flushBefore(PSSInst inst, PSSExpression... exprs) {
		Boolean inert = null;
		for (PSSExpression e : exprs) {
			if (e == null || e instanceof PSSPrimaryExpression)
				continue;
			if (readsOwnData(inst, e)) {
				if (inert == null)
					inert = inst.recordedTraversals().pendingIsInert();
				if (inert)
					continue;
			}
			inst.flushTraversals();
			return;
		}
	}

	/**
	 * Whether every path of e, evaluated in inst, starts at a data field of the action of
	 * inst, at an index or iterator of a loop of its activity, at an enum item or at a
	 * static constant; a path that starts at an action handle, a flow object reference, a
	 * component or a reference does not, nor does an expression that calls a function.
	 */
	private static boolean readsOwnData(PSSInst inst, PSSExpression e) {
		List<PSSExpression> paths = PSSPathReads.paths(e);
		if (paths == null)
			return false;
		PSSInst owner = inst;
		while (owner != null && !(owner instanceof PSSActionInst))
			owner = owner.getParent();
		if (owner == null)
			return false;
		for (PSSExpression p : paths) {
			PSSInst first = firstOf(p, inst);
			// a static constant not read yet in the run has no value, which only its
			// initializer gives it; it is found by its declaration
			if (first == null)
				first = PSSStaticConstInst.unevaluated(() -> firstOf(p, inst));
			if (first == null || !(constant(first) || ownData(first, owner)))
				return false;
		}
		return true;
	}

	/** The instance the first name of p names in inst, or the constant a qualified p names. */
	private static PSSInst firstOf(PSSExpression p, PSSInst inst) {
		PSSInst first = PSSPathReads.first(p, inst);
		return first != null ? first : PSSPathReads.qualifiedConstant(p, inst);
	}

	/** Whether inst is an enum item or a static constant, whose value no solve changes. */
	private static boolean constant(PSSInst inst) {
		return inst instanceof PSSEnumItemInst || inst instanceof PSSStaticConstInst || inst.constOf() != null;
	}

	/**
	 * Whether first is data under owner that no handle, reference or component holds;
	 * owner itself, which a path through 'this' starts at, is not.
	 */
	private static boolean ownData(PSSInst first, PSSInst owner) {
		if (first == owner)
			return false;
		for (PSSInst i = first; i != owner; i = i.getParent()) {
			if (i == null || i instanceof PSSActionInst || i instanceof PSSFlowRefInst || i instanceof PSSComponentInst
					|| i instanceof PSSRefInst)
				return false;
			if (i instanceof PSSArrayInst) {
				for (PSSInst element : ((PSSArrayInst) i).elements()) {
					if (element instanceof PSSActionInst || element instanceof PSSFlowRefInst
							|| element instanceof PSSComponentInst || element instanceof PSSRefInst)
						return false;
				}
			}
		}
		return true;
	}
}
