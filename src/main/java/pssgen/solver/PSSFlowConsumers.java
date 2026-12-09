package pssgen.solver;

import java.util.*;

import pssgen.expr.PSSExpression;
import pssgen.expr.PSSPathReads;
import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSArrayInst;
import pssgen.inst.PSSEnumItemInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSIScalarInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSIntInst;
import pssgen.inst.PSSStructInst;
import pssgen.util.PSSException;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;
import pssgen.value.PSSVal;

/**
 * PSS 3.1 Section 13.4.3: the values of a flow object "shall satisfy all constraints
 * coming from the action that outputs it and actions that input it". PSSGen solves the
 * object with each action that refers to it, one after the other, so the solve of an
 * action is given the constraints kept for the actions solved before it on the objects
 * it randomizes, each in the scope of its own action, whose fields are values in that
 * solve: the values it gives the object satisfy them with its own constraints, or it
 * finds none.
 *
 * When the scenario is complete, each object has the values that the output prints,
 * and the constraints kept for the actions that input it are checked on them: the run
 * stops at one that does not hold, as after an exec block that writes the object.
 *
 * The constraints kept for an action are the expression constraints that its solve
 * applied, those of its type and those of the with block of its traversal, that read
 * attributes of the object of one of its inputs or outputs and otherwise only static
 * constants already read in the run and scalar fields of that action, or scalar
 * members and elements of its struct and array fields, through paths that call no
 * function or method and index no map or set (see PSSPathReads.paths and resolve).
 * Each field such a path starts from is recorded whole when the solve of the action is
 * complete, and the constraint is evaluated with those values, so an index or an
 * operand that the evaluation reads only on other values of the object is read with
 * them too. A constraint of another form, or one that reads any other instance, is not
 * kept.
 */
public final class PSSFlowConsumers {

	/**
	 * A constraint of an action on the object of one of its references, an input or an
	 * output, with the values its solve gave the fields it reads.
	 */
	private static final class Kept {
		final PSSActionInst action;
		final PSSFlowRefInst ref;
		final PSSExpressionConstraint constraint;
		final List<PSSInst> own;
		final List<PSSVal> values;

		Kept(PSSActionInst action, PSSFlowRefInst ref, PSSExpressionConstraint constraint, List<PSSInst> own,
				List<PSSVal> values) {
			this.action = action;
			this.ref = ref;
			this.constraint = constraint;
			this.own = own;
			this.values = values;
		}
	}

	/** the constraints on the flow objects of the actions solved, in the order of their solves */
	private final List<Kept> m_kept = new ArrayList<Kept>();

	/** the entries of m_kept per reference */
	private final Map<PSSFlowRefInst, List<Kept>> m_of_ref = new IdentityHashMap<PSSFlowRefInst, List<Kept>>();

	/** per flow object, the action whose solve last gave it values */
	private final Map<PSSStructInst, PSSActionInst> m_last = new IdentityHashMap<PSSStructInst, PSSActionInst>();

	/**
	 * per action solved, the references to its flow objects of the actions that did not
	 * take part in the scenario when it was solved: the activity may reach them later
	 */
	private final Map<PSSActionInst, List<PSSFlowRefInst>> m_unreached = new IdentityHashMap<PSSActionInst, List<PSSFlowRefInst>>();

	private PSSFlowConsumers() {
	}

	/**
	 * @param run a run
	 * @return the constraints kept for the flow objects of the actions solved in run
	 */
	public static PSSFlowConsumers of(PSSRun run) {
		return run.state(PSSFlowConsumers.class, PSSFlowConsumers::new);
	}

	/**
	 * Called when the solve of action is complete, before its post_solve: the solve is
	 * the last to give values to each flow object of action that it does not read
	 * unchanged, and the constraints of action on the objects of its inputs and outputs
	 * are kept. A solve that does not complete, as one that is taken back for another
	 * component context or another output to read, does not come here.
	 *
	 * @param action an action whose solve is complete
	 * @param member the constraints of the type of action that its solve applied
	 * @param with   the constraints of the with block of its traversal that its solve applied
	 */
	public void solved(PSSActionInst action, PSSConstraintList member, PSSConstraintList with) {
		List<PSSFlowRefInst> refs = new ArrayList<PSSFlowRefInst>();
		for (PSSInst child : action.getInsts()) {
			if (!(child instanceof PSSFlowRefInst) || !(((PSSFlowRefInst) child).getVar() instanceof PSSStructInst))
				continue;
			PSSFlowRefInst ref = (PSSFlowRefInst) child;
			if (!ref.isFixed())
				m_last.put((PSSStructInst) ref.getVar(), action);
			refs.add(ref);
			for (PSSFlowRefInst other : ((PSSStructInst) ref.getVar()).getReferences()) {
				if (other.getParent() instanceof PSSActionInst && other.getParent() != action
						&& !((PSSActionInst) other.getParent()).isInScenario())
					m_unreached.computeIfAbsent(action, a -> new ArrayList<PSSFlowRefInst>()).add(other);
			}
		}
		if (refs.isEmpty())
			return;
		keep(action, refs, member);
		keep(action, refs, with);
	}

	/** The values that hold() gave fields of actions solved before, to give back. */
	public static final class Held {
		private final List<PSSInst> fields = new ArrayList<PSSInst>();
		private final List<PSSVal> values = new ArrayList<PSSVal>();

		/** Gives each field back the value it had before hold(). */
		public void release() {
			for (int i = 0; i < fields.size(); i++)
				fields.get(i).assign(values.get(i));
			fields.clear();
			values.clear();
		}
	}

	/**
	 * The constraints kept for the actions solved before action on the flow objects that
	 * the solve of action randomizes: those of its references that do not read their
	 * object unchanged. Of the entries that one constraint has on one object with the
	 * same values of the fields it reads, as those of the traversals of one handle in a
	 * loop, the first stands for all: they hold on the same values of the object.
	 */
	private List<Kept> before(PSSActionInst action) {
		List<Kept> res = new ArrayList<Kept>();
		if (m_kept.isEmpty())
			return res;
		Set<PSSInst> objects = Collections.newSetFromMap(new IdentityHashMap<PSSInst, Boolean>());
		for (PSSInst child : action.getInsts()) {
			if (!(child instanceof PSSFlowRefInst) || ((PSSFlowRefInst) child).isFixed()
					|| !(((PSSFlowRefInst) child).getVar() instanceof PSSStructInst))
				continue;
			PSSStructInst object = (PSSStructInst) ((PSSFlowRefInst) child).getVar();
			if (!objects.add(object))
				continue;
			Map<PSSExpressionConstraint, Set<String>> met = new IdentityHashMap<PSSExpressionConstraint, Set<String>>();
			for (PSSFlowRefInst ref : object.getReferences()) {
				List<Kept> of_ref = ref.getParent() == action ? null : m_of_ref.get(ref);
				if (of_ref == null)
					continue;
				for (Kept k : of_ref) {
					StringBuilder values = new StringBuilder();
					for (PSSVal v : k.values)
						values.append(v.getText()).append('\n');
					if (met.computeIfAbsent(k.constraint, c -> new HashSet<String>()).add(values.toString()))
						res.add(k);
				}
			}
		}
		return res;
	}

	/**
	 * Gives solver, which solves action, the constraints kept for the actions solved
	 * before on the flow objects it randomizes (PSS 3.1 Section 13.4.3), each in the scope
	 * of its own action.
	 *
	 * @param solver the solver of action
	 * @param action an action that is about to be solved
	 */
	public void addTo(PSSSolver solver, PSSActionInst action) {
		for (Kept k : before(action))
			solver.add(k.action, k.constraint);
	}

	/**
	 * Gives the fields that the constraints of addTo read in their own actions the values
	 * the solves of those actions gave them, for the solve of action: a post_solve may
	 * have written them since.
	 *
	 * @param action an action that is about to be solved
	 * @return the values to give back when the solve ends
	 */
	public Held hold(PSSActionInst action) {
		Held held = new Held();
		for (Kept k : before(action)) {
			for (int i = 0; i < k.own.size(); i++) {
				PSSVal now = k.own.get(i).toVal();
				if (!now.getText().equals(k.values.get(i).getText())) {
					held.fields.add(k.own.get(i));
					held.values.add(now);
					k.own.get(i).assign(k.values.get(i));
				}
			}
		}
		return held;
	}

	/**
	 * Names, after the failure of the solve of action, the constraints of addTo, which
	 * are declared in other actions.
	 *
	 * @param e      the failure of the solve
	 * @param action the action solved
	 * @return the failure to report
	 */
	public PSSException withConstraints(PSSException e, PSSActionInst action) {
		List<String> items = new ArrayList<String>();
		List<String> late = new ArrayList<String>();
		Set<PSSInst> objects = Collections.newSetFromMap(new IdentityHashMap<PSSInst, Boolean>());
		for (PSSInst child : action.getInsts()) {
			if (child instanceof PSSFlowRefInst)
				objects.add(((PSSFlowRefInst) child).getVar());
		}
		Set<PSSActionInst> producers = Collections.newSetFromMap(new IdentityHashMap<PSSActionInst, Boolean>());
		for (Kept k : before(action)) {
			String item = "'" + k.constraint.getText() + "' of '" + k.action.getHierarchyId() + "'";
			if (!items.contains(item))
				items.add(item);
			if (producers.add(k.action)) {
				String reached = reachedLater(k.action, objects);
				if (reached != null)
					late.add("the solve of '" + k.action.getHierarchyId() + "' did not apply the default constraints of "
						+ reached + ", which the activity reached after it");
			}
		}
		if (items.isEmpty())
			return e;
		String detail = "; the solve of '" + action.getHierarchyId() + "' also applies these constraints of the"
			+ " actions solved before on its flow objects (PSS 3.1 Section 13.4.3): " + String.join(", ", items);
		if (!late.isEmpty())
			detail += "; " + String.join("; ", late) + ": PSSGen does not look ahead to the actions that an activity"
				+ " traverses later (PSS 3.1 Section 13.4.9)";
		return e.withDetail(detail);
	}

	/**
	 * The actions, quoted and joined, that did not take part in the scenario when
	 * producer was solved, take part now, and have default constraints through a
	 * reference to one of objects, which a solve of that object applies (PSS 3.1 Section
	 * 13.1.11 h)); null when there is none.
	 */
	private String reachedLater(PSSActionInst producer, Set<PSSInst> objects) {
		List<PSSFlowRefInst> refs = m_unreached.get(producer);
		if (refs == null)
			return null;
		List<String> names = new ArrayList<String>();
		for (PSSFlowRefInst r : refs) {
			PSSActionInst a = (PSSActionInst) r.getParent();
			String name = "'" + a.getHierarchyId() + "'";
			if (objects.contains(r.getVar()) && a.isInScenario() && !names.contains(name)
					&& !PSSFlowDefaults.actionDefaults(a, r).isEmpty())
				names.add(name);
		}
		return names.isEmpty() ? null : String.join(", ", names);
	}

	/**
	 * Called when the scenario is complete, before its output is written: each constraint
	 * kept for an input is checked on the object the input refers to then, whose values
	 * the output prints. A constraint whose action is the last to solve the object was
	 * applied by that solve, so it holds and is not evaluated. The constraints kept for
	 * an output are not checked: the post_solve of a producer may give the attributes of
	 * its object the values that the consumers read.
	 */
	public void complete() {
		for (Kept k : m_kept) {
			if (k.ref.isOutput() || !(k.ref.getVar() instanceof PSSStructInst))
				continue;
			PSSActionInst later = m_last.get(k.ref.getVar());
			if (later != null && later != k.action)
				check(k, later);
		}
	}

	private static void check(Kept k, PSSActionInst later) {
		// a post_solve or a later write may have changed a field the constraint reads
		// since the solve of its action; the constraint is evaluated with the values that
		// solve gave, and each field written is given back its value afterwards
		List<PSSInst> written = new ArrayList<PSSInst>();
		List<PSSVal> now = new ArrayList<PSSVal>();
		// the values may come from that solve or from a later write, as a post_solve, so the
		// message places them in time rather than naming what gave them
		String what = "after the solve of '" + later.getHierarchyId() + "' the flow object of '"
			+ k.ref.getHierarchyId() + "' has values on which this constraint of '" + k.action.getHierarchyId() + "' ";
		try {
			for (int i = 0; i < k.own.size(); i++) {
				PSSVal v = k.own.get(i).toVal();
				if (!v.getText().equals(k.values.get(i).getText())) {
					written.add(k.own.get(i));
					now.add(v);
					k.own.get(i).assign(k.values.get(i));
				}
			}
			if (k.constraint.getExpression().eval(k.action).toBool())
				return;
			what += "is false";
		} catch (PSSException e) {
			// a PSS-ERROR of the expression, as a division by zero, is what the constraint
			// meets on these values; a Fatal, which has no identifier, is a defect and
			// stops the run as it is
			if (e.getID() == null)
				throw e;
			what += "cannot be evaluated (" + PSSFlowConstraints.errorText(e) + ")";
		} finally {
			for (int i = 0; i < written.size(); i++)
				written.get(i).assign(now.get(i));
		}
		PSSMessage.Error("UNSUPPORTED", k.constraint.where() + PSSMessage.unsupported(LABEL, what,
			k.constraint.getText()));
	}

	private static final String LABEL = "a solve of a flow object under the constraints of every action that inputs"
		+ " it (PSS 3.1 Section 13.4.3)";

	private void keep(PSSActionInst action, List<PSSFlowRefInst> refs, PSSConstraintList list) {
		for (int i = 0; i < list.size(); i++) {
			PSSConstraint c = list.get(i);
			if (!(c instanceof PSSExpressionConstraint) || c instanceof PSSDefaultDisableConstraint)
				continue;
			Kept k = kept(action, refs, (PSSExpressionConstraint) c);
			if (k != null) {
				m_kept.add(k);
				m_of_ref.computeIfAbsent(k.ref, r -> new ArrayList<Kept>()).add(k);
			}
		}
	}

	/**
	 * The entry for c, a constraint of action, or null when c is not kept: when a path
	 * in it cannot be read without a call, reads no attribute of the object of one of refs
	 * or of more than one object, or reads an instance other than those and static
	 * constants and scalar instances of action. The paths are resolved as the solve of
	 * action has just resolved them, by PSSPathReads.resolve, which creates nothing: a
	 * path it does not resolve, as one that indexes a map, makes c not kept. A
	 * bit-select of an integer is resolved as a mark on the integer that the read of its
	 * value clears, so that read follows each resolution.
	 */
	private static Kept kept(PSSActionInst action, List<PSSFlowRefInst> refs, PSSExpressionConstraint c) {
		List<PSSExpression> paths = PSSPathReads.paths(c.getExpression());
		if (paths == null)
			return null;
		PSSFlowRefInst ref = null;
		Set<PSSInst> fields = Collections.newSetFromMap(new IdentityHashMap<PSSInst, Boolean>());
		for (PSSExpression p : paths) {
			List<PSSInst> insts;
			try {
				insts = PSSPathReads.resolve(p, action);
			} catch (PSSException e) {
				// a PSS-ERROR is met by an operand that the evaluation does not reach on these
				// values, as an element past the end of a rand list behind a false operand of
				// &&; a Fatal, which has no identifier, is a defect and stops the run as it is
				if (e.getID() == null)
					throw e;
				return null;
			}
			if (insts == null)
				return null;
			for (PSSInst i : insts) {
				if (i instanceof PSSIntInst && ((PSSIntInst) i).isAccessBitSelect())
					i.toVal();
			}
			for (PSSInst i : insts) {
				PSSFlowRefInst on = refOf(i, refs);
				if (on != null) {
					if (ref != null && ref.getVar() != on.getVar())
						return null;
					if (ref == null)
						ref = on;
				} else if (i == null || isObject(i, refs)) {
					return null;
				} else if (i instanceof PSSIScalarInst && (i.constOf() != null || i instanceof PSSEnumItemInst)) {
					continue; // a static constant is never written (18.1.1.1 b)), so its value needs no record
				} else {
					PSSInst field = ownField(i, action);
					if (field == null)
						return null;
					fields.add(field);
				}
			}
		}
		if (ref == null)
			return null;
		List<PSSInst> own = new ArrayList<PSSInst>();
		for (PSSInst f : fields)
			scalars(f, own);
		List<PSSVal> values = new ArrayList<PSSVal>(own.size());
		for (PSSInst f : own)
			values.add(f.toVal());
		return new Kept(action, ref, c, own, values);
	}

	/** The first of refs whose object holds inst as an attribute, or null. */
	private static PSSFlowRefInst refOf(PSSInst inst, List<PSSFlowRefInst> refs) {
		if (inst == null)
			return null;
		for (PSSFlowRefInst in : refs) {
			if (inst != in.getVar() && PSSDefault.isUnder(inst, in.getVar()))
				return in;
		}
		return null;
	}

	/** True when inst is the object of one of refs. */
	private static boolean isObject(PSSInst inst, List<PSSFlowRefInst> refs) {
		for (PSSFlowRefInst in : refs) {
			if (inst == in.getVar())
				return true;
		}
		return false;
	}

	/**
	 * The field of action that holds inst, a scalar instance under action that is not an
	 * attribute of a flow object a reference refers to, or null for any other instance.
	 * The field is one whose parts keep their place: inst is in it through members of
	 * structs and elements of arrays only, as a list, a map or a set can change the
	 * element an index reads.
	 */
	private static PSSInst ownField(PSSInst inst, PSSActionInst action) {
		if (!(inst instanceof PSSIScalarInst))
			return null;
		for (PSSInst p = inst; p != null; p = p.getContainer()) {
			PSSInst c = p.getContainer();
			if (c == action)
				return p;
			if (c == null || c instanceof PSSActionInst)
				return null;
			if (c instanceof PSSStructInst) {
				if (((PSSStructInst) c).getTypeModel().getStructKind().isObject()
						&& !((PSSStructInst) c).getReferences().isEmpty())
					return null;
			} else if (!(c instanceof PSSArrayInst)) {
				return null;
			}
		}
		return null;
	}

	/** Adds the scalar instances of field, itself or its members and elements, to out. */
	private static void scalars(PSSInst field, List<PSSInst> out) {
		if (field instanceof PSSIScalarInst) {
			out.add(field);
		} else if (field instanceof PSSArrayInst) {
			for (PSSInst e : ((PSSArrayInst) field).elements())
				scalars(e, out);
		} else if (field instanceof PSSStructInst) {
			for (PSSInst m : field.getInsts())
				scalars(m, out);
		}
	}
}
