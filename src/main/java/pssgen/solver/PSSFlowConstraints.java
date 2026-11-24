package pssgen.solver;

import java.util.*;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSBoolInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSScope;
import pssgen.inst.PSSStructInst;
import pssgen.model.PSSActionModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSStructKind;
import pssgen.util.PSSException;

/**
 * The constraints of an action on the flow object of one of its inputs that can be
 * judged before the action is solved. PSS 3.1 Section 13.4.3: the values of a flow
 * object "shall satisfy all constraints coming from the action that outputs it and
 * actions that input it".
 */
public final class PSSFlowConstraints {

	private PSSFlowConstraints() {
	}

	/**
	 * The constraints of action, those of its type and then the in-line ones of its
	 * traversal, whose instances all are attributes of object. A constraint that reads a
	 * field of action reads one that exists only once action is traversed, and its
	 * instances cannot be resolved here: it is left to the solve.
	 *
	 * @param action an action, not yet traversed
	 * @param object a flow object that a reference of action refers to
	 * @return the constraints, in that order
	 */
	public static List<PSSExpressionConstraint> onObject(PSSActionInst action, PSSStructInst object) {
		List<PSSExpressionConstraint> out = new ArrayList<PSSExpressionConstraint>();
		PSSModel type = action.getTypeDecl();
		if (type instanceof PSSActionModel)
			addOnObject(action, ((PSSActionModel) type).getConstraint(), object, out);
		addOnObject(action, action.getConstraintList(), object, out);
		return out;
	}

	private static void addOnObject(PSSInst ctx, PSSConstraintList list, PSSStructInst object,
			List<PSSExpressionConstraint> out) {
		for (int i = 0; i < list.size(); i++) {
			PSSConstraint c = list.get(i);
			if (c instanceof PSSExpressionConstraint && readsOnly(ctx, (PSSExpressionConstraint) c, object))
				out.add((PSSExpressionConstraint) c);
		}
	}

	/** True when c, evaluated in ctx, reads at least one instance and every one is in object. */
	private static boolean readsOnly(PSSInst ctx, PSSExpressionConstraint c, PSSStructInst object) {
		List<PSSInst> insts;
		try {
			insts = c.getExpression().getInsts(ctx);
		} catch (RuntimeException e) {
			return false;
		}
		if (insts.isEmpty())
			return false;
		for (PSSInst i : insts) {
			if (i == null || !PSSDefault.isUnder(i, object) || i == object)
				return false;
		}
		return true;
	}

	/**
	 * The constraints of action, those of its type and then the in-line ones of its
	 * traversal, that read at least one attribute of object and whose other instances
	 * are decided (see isDecided): with object read unchanged, such a constraint is a
	 * constant in the solve of action. A constraint that also reads a value that is not
	 * decided, such as a field of action, of a component or of an action not solved yet,
	 * is left to the solve.
	 *
	 * @param action an action, not yet solved
	 * @param object a flow object, solved, that a reference of action refers to
	 * @return the constraints, in that order
	 */
	public static List<PSSExpressionConstraint> decidedOn(PSSActionInst action, PSSStructInst object) {
		List<PSSExpressionConstraint> out = new ArrayList<PSSExpressionConstraint>();
		PSSModel type = action.getTypeDecl();
		if (type instanceof PSSActionModel)
			addDecidedOn(action, ((PSSActionModel) type).getConstraint(), object, out);
		addDecidedOn(action, action.getConstraintList(), object, out);
		return out;
	}

	private static void addDecidedOn(PSSActionInst action, PSSConstraintList list, PSSStructInst object,
			List<PSSExpressionConstraint> out) {
		for (int i = 0; i < list.size(); i++) {
			PSSConstraint c = list.get(i);
			if (c instanceof PSSExpressionConstraint && readsDecided(action, (PSSExpressionConstraint) c, object))
				out.add((PSSExpressionConstraint) c);
		}
	}

	/** True when c, evaluated in action, reads an attribute of object and only decided other instances. */
	private static boolean readsDecided(PSSActionInst action, PSSExpressionConstraint c, PSSStructInst object) {
		List<PSSInst> insts;
		try {
			insts = c.getExpression().getInsts(action);
		} catch (RuntimeException e) {
			return false;
		}
		boolean on_object = false;
		for (PSSInst i : insts) {
			if (i == null || i == object)
				return false;
			if (PSSDefault.isUnder(i, object))
				on_object = true;
			else if (!isDecided(i, action))
				return false;
		}
		return on_object;
	}

	/**
	 * Tells whether the constraints of action provably have no solution with the values
	 * that object has: those of its type and the in-line ones of its traversal that read
	 * an int, bit or bool rand field of action and otherwise only attributes of object and
	 * decided values (see isDecided), when at least one of them reads object. Only the
	 * comparisons that the propagation of the solver reads are judged, from the domains of
	 * the declarations of those fields; a constraint that it cannot read leaves the
	 * question to the solve. The fields of action exist only once it is traversed, and
	 * before that nothing is judged.
	 *
	 * An error that the propagation reports while it evaluates the parts that read only
	 * the object and decided values rules out the values of the object, as in firstFalse.
	 *
	 * @param action an action, traversed and not yet solved
	 * @param object a flow object, solved, that a reference of action refers to
	 * @return why the values of object leave the constraints no solution, or null
	 */
	public static String noSolution(PSSActionInst action, PSSStructInst object) {
		PSSConstraintList on = new PSSConstraintList();
		boolean[] reads_object = { false };
		PSSModel type = action.getTypeDecl();
		if (type instanceof PSSActionModel)
			addWithFields(action, ((PSSActionModel) type).getConstraint(), object, on, reads_object);
		addWithFields(action, action.getConstraintList(), object, on, reads_object);
		if (!reads_object[0])
			return null;
		try {
			LinkedHashMap<PSSInst, PSSConstraintList> constraints = new LinkedHashMap<PSSInst, PSSConstraintList>();
			constraints.put(action, on);
			PSSPropagator prop = new PSSPropagator(constraints, v -> isOwnScalar(v, action));
			LinkedHashMap<PSSInst, PSSIntDomain> base = new LinkedHashMap<PSSInst, PSSIntDomain>();
			for (PSSInst v : prop.variables())
				base.put(v, (PSSIntDomain) v.getInitDomain());
			if (prop.narrow(base))
				return null;
			return "the constraints of '" + action.getHierarchyId() + "' leave no value of '"
				+ prop.emptyVariable().getHierarchyId() + "' with its values";
		} catch (PSSException e) {
			return "the constraints of '" + action.getHierarchyId() + "' cannot be evaluated on its values ("
				+ errorText(e) + ")";
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static void addWithFields(PSSActionInst action, PSSConstraintList list, PSSStructInst object,
			PSSConstraintList out, boolean[] reads_object) {
		for (int i = 0; i < list.size(); i++) {
			PSSConstraint c = list.get(i);
			if (!(c instanceof PSSExpressionConstraint) || c instanceof PSSDefaultDisableConstraint)
				continue;
			int reads = readsFields(action, (PSSExpressionConstraint) c, object);
			if (reads != NOT_JUDGED) {
				out.add(c);
				if (reads == FIELDS_AND_OBJECT)
					reads_object[0] = true;
			}
		}
	}

	private static final int NOT_JUDGED = 0, FIELDS = 1, FIELDS_AND_OBJECT = 2;

	/**
	 * FIELDS_AND_OBJECT when c, evaluated in action, reads a rand field of action (see
	 * isOwnScalar) and an attribute of object and otherwise only decided instances, FIELDS
	 * when it reads such a field and only decided other instances, and NOT_JUDGED
	 * otherwise.
	 */
	private static int readsFields(PSSActionInst action, PSSExpressionConstraint c, PSSStructInst object) {
		List<PSSInst> insts;
		try {
			insts = c.getExpression().getInsts(action);
		} catch (RuntimeException e) {
			return NOT_JUDGED;
		}
		boolean on_object = false, own = false;
		for (PSSInst i : insts) {
			if (i == null || i == object)
				return NOT_JUDGED;
			if (PSSDefault.isUnder(i, object))
				on_object = true;
			else if (isOwnScalar(i, action))
				own = true;
			else if (!isDecided(i, action))
				return NOT_JUDGED;
		}
		if (!own)
			return NOT_JUDGED;
		return on_object ? FIELDS_AND_OBJECT : FIELDS;
	}

	/**
	 * True for an int, bit or bool rand field of action, or of a rand struct in it, also
	 * one of a flow object type that no reference refers to.
	 */
	private static boolean isOwnScalar(PSSInst v, PSSActionInst action) {
		if (!(v instanceof PSSIntInst || v instanceof PSSBoolInst) || !v.isRand())
			return false;
		for (PSSInst p = v.getContainer(); p != null; p = p.getContainer()) {
			if (p == action)
				return true;
			if (p instanceof PSSActionInst || !(p instanceof PSSStructInst) || !p.isRand()
					|| ((PSSStructInst) p).getTypeModel().getStructKind().isObject()
						&& !((PSSStructInst) p).getReferences().isEmpty())
				return false;
		}
		return false;
	}

	/**
	 * Tells whether inst holds the value it has in the solve of action: it is a field of
	 * an action that is solved, or an attribute of a buffer object that a solved action
	 * refers to and that no reference of action, other than one that reads it unchanged,
	 * refers to. Between the decision of an input of action and its solve, the actions
	 * solved are those inferred for the inputs of action and the actions that their
	 * activities traverse. A solved action is not solved again. Such an action refers to
	 * an object that existed before only through an input that reads it unchanged, as an
	 * output is reused only when no action that may still solve its object refers to it
	 * (see PSSFlowObjects.isEligible), and the traversal of action writes only its own
	 * fields. So such values do not change before the solve of action, unless the
	 * post_solve of one of those actions assigns an attribute of its input. An object
	 * that action refers to is randomized in its solve unless the reference reads it
	 * unchanged. A field of action, a field of a component, which an exec block may write,
	 * a field of an action not solved yet, and an attribute of an object no solved action
	 * refers to are not decided. A field of a flow object type that no reference refers to
	 * is a field of the action it is in.
	 */
	private static boolean isDecided(PSSInst inst, PSSActionInst action) {
		for (PSSInst p = inst; p != null; p = p.getContainer()) {
			if (p == action)
				return false;
			if (p instanceof PSSActionInst)
				return ((PSSActionInst) p).isSolved();
			if (p instanceof PSSStructInst && ((PSSStructInst) p).getTypeModel().getStructKind().isObject()
					&& !((PSSStructInst) p).getReferences().isEmpty()) {
				if (((PSSStructInst) p).getTypeModel().getStructKind() != PSSStructKind.BUFFER)
					return false;
				boolean solved = false;
				for (PSSFlowRefInst q : ((PSSStructInst) p).getReferences()) {
					PSSInst a = q.getParent();
					if (a == action && !q.isFixed())
						return false;
					if (a instanceof PSSActionInst && ((PSSActionInst) a).isInScenario()
							&& ((PSSActionInst) a).isSolved())
						solved = true;
				}
				return solved;
			}
		}
		return false;
	}

	/**
	 * Why the first constraint of list that does not hold on the values its instances
	 * have rules them out.
	 *
	 * An error that the evaluation reports, such as a division by zero (PSS 3.1 Section
	 * 8.5.1), comes from the values of the object, as the other instances are decided:
	 * it rules out these values, not the model, so it is a reason too. A constraint whose
	 * instances the evaluation cannot read is left to the solve.
	 *
	 * @param action the action the constraints are evaluated in
	 * @param list   constraints of decidedOn
	 * @return the reason, or null when all hold or are left to the solve
	 */
	public static String firstFalse(PSSActionInst action, List<PSSExpressionConstraint> list) {
		for (PSSExpressionConstraint c : list) {
			boolean holds;
			try {
				holds = c.getExpression().eval(action).toBool();
			} catch (PSSException e) {
				return "'" + c.getText() + "' cannot be evaluated on its values (" + errorText(e) + ")";
			} catch (RuntimeException e) {
				continue;
			}
			if (!holds)
				return "'" + c.getText() + "' does not hold on its values";
		}
		return null;
	}

	/**
	 * The text of e as a reason quotes it: its message, after its identifier in brackets
	 * when it has one.
	 *
	 * @param e an exception that the evaluation or the solve reported
	 * @return the text
	 */
	public static String errorText(PSSException e) {
		return e.getID() == null ? e.getMessage() : "[" + e.getID() + "] " + e.getMessage();
	}

	/**
	 * Annex E b) 2) iii 1 and v: a candidate declares "a matching object type with
	 * consistent data constraints", and an inferred one is an anonymous instance of an
	 * action type. Tells whether no values of the attributes
	 * of object satisfy at once the constraints of the action type on its reference refId,
	 * when that reference refers to object, the constraints of the object's type, and
	 * consumer, the constraints of an input on the object. Only the comparisons that the
	 * propagation of the solver reads are judged; a type that it cannot judge is not
	 * contradicting. No domain is assigned.
	 *
	 * @param type     an action type
	 * @param refId    the name of its output reference of the type of object
	 * @param object   a flow object, not yet solved
	 * @param consumer constraints of onObject, of the action that inputs object
	 * @param ctx      the action whose constraints consumer are
	 * @return true when the constraints provably contradict
	 */
	public static boolean contradicts(PSSActionModel type, String refId, PSSStructInst object,
			List<PSSExpressionConstraint> consumer, PSSActionInst ctx) {
		PSSActionInst inst = type.declInst(true);
		inst.setRun(ctx.run());
		PSSFlowRefInst ref = (PSSFlowRefInst) inst.findInstance(refId, PSSScope.Context.FLOW_REF);
		ref.bind(object);
		try {
			LinkedHashMap<PSSInst, PSSConstraintList> constraints = new LinkedHashMap<PSSInst, PSSConstraintList>();
			PSSConstraintList own = new PSSConstraintList();
			List<PSSExpressionConstraint> of_type = new ArrayList<PSSExpressionConstraint>();
			addOnObject(inst, type.getConstraint(), object, of_type);
			for (PSSExpressionConstraint c : of_type)
				own.add(c);
			constraints.put(inst, own);
			PSSConstraintList in = new PSSConstraintList();
			for (PSSExpressionConstraint c : consumer)
				in.add(c);
			constraints.put(ctx, in);
			constraints.put(object, object.getTypeModel().getConstraintList());
			PSSPropagator prop = new PSSPropagator(constraints,
				v -> (v instanceof PSSIntInst || v instanceof PSSBoolInst) && v.isRand() && PSSDefault.isUnder(v, object));
			LinkedHashMap<PSSInst, PSSIntDomain> base = new LinkedHashMap<PSSInst, PSSIntDomain>();
			for (PSSInst v : prop.variables())
				base.put(v, (PSSIntDomain) v.getInitDomain());
			return !prop.narrow(base);
		} catch (RuntimeException e) {
			return false;
		} finally {
			ref.bind(null);
		}
	}
}
