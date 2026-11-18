package pssgen.activity;

import java.util.*;

import pssgen.expr.PSSEqualExpression;
import pssgen.expr.PSSExpression;
import pssgen.expr.PSSRefPathExpression;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSStructInst;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSModel;
import pssgen.solver.PSSConstraint;
import pssgen.solver.PSSConstraintList;
import pssgen.solver.PSSDefaultDisableConstraint;
import pssgen.solver.PSSExpressionConstraint;
import pssgen.solver.PSSFlowDefaults;
import pssgen.util.PSSMessage;

/**
 * An equality constraint between two flow object references, x == y at the top of a
 * constraint or with block. PSS 3.1 Section 8.5.3: it holds when both refer to the same
 * entity, so it states that they refer to one object (Section 14.1, Example 191: "the
 * same object"; 13.4.3: input references "constrained to indicate that they refer to the
 * same object"). It is applied as a bind statement is (Section 11.9), and the solver does
 * not see it. Two forms are recognized: both operands references of the action that
 * holds the constraint (own), or both a reference of one of its sub-action handles, h.x
 * (sub). In a member constraint an operand may start with this, which there is the
 * action that holds the constraint; in a with block this is the traversing action
 * (Section 13.1.4), so an operand that starts with it is not recognized. Any other
 * comparison of a reference is evaluated and stops as unsupported (see
 * PSSFlowRefInst.toVal).
 */
public final class PSSFlowEquality {
	private final PSSExpressionConstraint m_constraint;
	private final PSSFlowRefInst m_left;
	private final PSSFlowRefInst m_right;
	private final boolean m_sub;

	private PSSFlowEquality(PSSExpressionConstraint constraint, PSSFlowRefInst left, PSSFlowRefInst right,
			boolean sub) {
		m_constraint = constraint;
		m_left = left;
		m_right = right;
		m_sub = sub;
	}

	/**
	 * c as an equality between two references of action, or of its sub-action handles,
	 * or null when it is another constraint.
	 *
	 * @param member whether c is a constraint of the type of action, where a path that
	 *               starts with this starts at action (PSS 3.1 Section 13.1.4 gives this
	 *               in a with block the action that traverses action)
	 */
	private static PSSFlowEquality of(PSSActionInst action, PSSConstraint c, boolean member) {
		if (!(c instanceof PSSExpressionConstraint) || c instanceof PSSDefaultDisableConstraint)
			return null;
		PSSExpression e = ((PSSExpressionConstraint) c).getExpression();
		if (!(e instanceof PSSEqualExpression))
			return null;
		PSSExpression l = ((PSSEqualExpression) e).getLeft();
		PSSExpression r = ((PSSEqualExpression) e).getRight();
		if (!(l instanceof PSSRefPathExpression) || !(r instanceof PSSRefPathExpression))
			return null;
		List<String> lp = ((PSSRefPathExpression) l).plainIds();
		List<String> rp = lp == null ? null : ((PSSRefPathExpression) r).plainIds();
		if (rp == null)
			return null;
		if (member) {
			lp = withoutThis(lp);
			rp = withoutThis(rp);
		}
		if (lp.isEmpty() || lp.size() != rp.size() || lp.size() > 2)
			return null;
		PSSFlowRefInst left = resolve(action, lp);
		PSSFlowRefInst right = left == null ? null : resolve(action, rp);
		if (right == null)
			return null;
		return new PSSFlowEquality((PSSExpressionConstraint) c, left, right, lp.size() == 2);
	}

	/** ids without a first this. */
	private static List<String> withoutThis(List<String> ids) {
		return ids.size() > 1 && ids.get(0).equals("this") ? ids.subList(1, ids.size()) : ids;
	}

	/** The reference that names, from action, x or h.x with h a sub-action handle, or null. */
	private static PSSFlowRefInst resolve(PSSActionInst action, List<String> ids) {
		PSSInst first = child(action, ids.get(0));
		if (ids.size() == 1)
			return first instanceof PSSFlowRefInst ? (PSSFlowRefInst) first : null;
		if (!(first instanceof PSSActionInst))
			return null;
		PSSInst ref = child(first, ids.get(1));
		return ref instanceof PSSFlowRefInst ? (PSSFlowRefInst) ref : null;
	}

	private static PSSInst child(PSSInst parent, String id) {
		for (PSSInst c : parent.getInsts()) {
			if (c.getId().equals(id))
				return c;
		}
		return null;
	}

	/** The equalities of action of one form: its type's constraints, then those of the with block. */
	private static List<PSSFlowEquality> of(PSSActionInst action, boolean sub) {
		List<PSSFlowEquality> out = null;
		PSSModel type = action.getTypeDecl();
		PSSConstraintList[] lists = { type instanceof PSSActionModel ? ((PSSActionModel) type).getConstraint() : null,
			action.getConstraintList() };
		for (int k = 0; k < lists.length; k++) {
			PSSConstraintList list = lists[k];
			for (int i = 0; list != null && i < list.size(); i++) {
				PSSFlowEquality eq = of(action, list.get(i), k == 0);
				if (eq != null && eq.m_sub == sub) {
					if (out == null)
						out = new ArrayList<PSSFlowEquality>();
					out.add(eq);
				}
			}
		}
		return out == null ? Collections.<PSSFlowEquality>emptyList() : out;
	}

	/**
	 * list without the equalities between references of inst that are applied as binds:
	 * those of the sub form, which the activity applies, and those of the own form when
	 * inst is traversed in an activity or inferred, which its record applies.
	 *
	 * @param inst   an action
	 * @param list   constraints of inst
	 * @param member whether list holds the constraints of the type of inst, else those of
	 *               the with block of its traversal
	 * @return list itself when it holds none
	 */
	public static PSSConstraintList withoutApplied(PSSActionInst inst, PSSConstraintList list, boolean member) {
		PSSConstraintList out = null;
		boolean own_applied = inst.getHolder() != null;
		for (int i = 0; i < list.size(); i++) {
			PSSConstraint c = list.get(i);
			PSSFlowEquality eq = of(inst, c, member);
			if (eq != null && (eq.m_sub || own_applied)) {
				if (out == null) {
					out = new PSSConstraintList();
					for (int j = 0; j < i; j++)
						out.add(list.get(j));
				}
			} else if (out != null) {
				out.add(c);
			}
		}
		return out == null ? list : out;
	}

	/**
	 * Applies the equalities between references of inst itself, of its type and of the
	 * with block of its traversal, when the traversal is recorded or the action inferred.
	 * The object they make belongs to this traversal, as the constraint holds for each
	 * traversal of the handle alone, until a statement that names the handle joins it.
	 * PSS 3.1 Section 13.1.11 h): the defaults through the references, those of the with
	 * block included, are compared at once.
	 *
	 * @param scope the instance that holds a new object
	 * @param inst  an action whose traversal is recorded, or an inferred action
	 */
	static void applyOwn(PSSInst scope, PSSActionInst inst) {
		for (PSSFlowEquality eq : of(inst, false)) {
			List<PSSFlowRefInst> refs = Arrays.asList(eq.m_left, eq.m_right);
			eq.checkTypes(inst);
			boolean of_traversal = true;
			for (PSSFlowRefInst r : refs) {
				if (r.getVar() != null && !(r.getVar() instanceof PSSStructInst && ((PSSStructInst) r.getVar()).isOfTraversal()))
					of_traversal = false;
			}
			PSSStructInst object = eq.join().join(scope, inst, refs, null);
			if (object == null)
				continue;
			if (of_traversal)
				object.setOfTraversal(true);
			PSSFlowDefaults.check(object.getReferences(), inst, eq.where(), eq.text());
		}
	}

	/**
	 * Applies the equalities between references of the sub-actions of action, of its
	 * type and of the with block of its traversal, once its activity is evaluated: every
	 * traversal of each handle is recorded, and each is named by the handle, as by a bind
	 * statement. PSS 3.1 Section 13.1.11 h): the object is compared with the others of the
	 * activity (PSSFlowDefaults.checkBinds), which reports a contradiction at the
	 * equality.
	 *
	 * @param action an action whose activity is evaluated
	 */
	public static void applySub(PSSActionInst action) {
		for (PSSFlowEquality eq : of(action, true)) {
			eq.checkTypes(action);
			List<PSSFlowRefInst> refs = new ArrayList<PSSFlowRefInst>(PSSFlowJoin.traversalRefs(eq.m_left));
			for (PSSFlowRefInst r : PSSFlowJoin.traversalRefs(eq.m_right)) {
				if (!refs.contains(r))
					refs.add(r);
			}
			PSSStructInst object = eq.join().join(action, action, refs, action);
			if (object != null) {
				object.setOfTraversal(false);
				action.addBoundObject(object);
			}
		}
	}

	private PSSFlowJoin join() {
		return PSSFlowJoin.ofEquality(where(), text());
	}

	/** "file:line:col: " of the constraint: that of its left operand. */
	private String where() {
		return m_constraint.getExpression() instanceof PSSEqualExpression
			? ((PSSEqualExpression) m_constraint.getExpression()).getLeft().where() : "";
	}

	private String text() {
		return m_constraint.getExpression().getText();
	}

	/**
	 * PSS 3.1 Section 8.5.3: the operands are of the same reference type, or one of a
	 * type derived from the other's; PSSGen has no derived flow object type, so both are
	 * of one declaration. A stream or state reference stops first, as in a bind.
	 */
	private void checkTypes(PSSActionInst holder) {
		m_left.rejectUnsupportedKind();
		m_right.rejectUnsupportedKind();
		if (m_left.getTypeModel() == m_right.getTypeModel())
			return;
		PSSMessage.Error("PSS 3.1 Section 8.5.3", where() + "'" + PSSFlowDefaults.name(m_left, holder) + "' and '"
			+ PSSFlowDefaults.name(m_right, holder) + "' are compared but are references to unrelated types '"
			+ m_left.getTypeModel().getId() + "' and '" + m_right.getTypeModel().getId() + "': '" + text() + "'");
	}
}
