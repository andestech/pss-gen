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
 * object with each action that refers to it, one after the other, and the solve of an
 * action applies only its own constraints, so a later solve can give the object values
 * on which a constraint of an action that input it before does not hold. When the
 * scenario is complete, each object has the values that the output prints, and the
 * constraints of the actions that input it are checked on them: the run stops at one
 * that does not hold, whether or not the constraints of the actions have a common
 * solution, which PSSGen does not search for.
 *
 * The constraints kept for an action are the expression constraints that its solve
 * applied, those of its type and those of the with block of its traversal, that read
 * attributes of the object of one or more of its inputs and otherwise only static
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

	/** A constraint of an action on the object of an input, with the values its solve gave the fields it reads. */
	private static final class Kept {
		final PSSActionInst consumer;
		final PSSFlowRefInst input;
		final PSSExpressionConstraint constraint;
		final List<PSSInst> own;
		final List<PSSVal> values;

		Kept(PSSActionInst consumer, PSSFlowRefInst input, PSSExpressionConstraint constraint, List<PSSInst> own,
				List<PSSVal> values) {
			this.consumer = consumer;
			this.input = input;
			this.constraint = constraint;
			this.own = own;
			this.values = values;
		}
	}

	/** the constraints of the inputs of the actions solved, in the order of their solves */
	private final List<Kept> m_kept = new ArrayList<Kept>();

	/** per flow object, the action whose solve last gave it values */
	private final Map<PSSStructInst, PSSActionInst> m_last = new IdentityHashMap<PSSStructInst, PSSActionInst>();

	private PSSFlowConsumers() {
	}

	/**
	 * @param run a run
	 * @return the constraints kept for the inputs of the actions solved in run
	 */
	public static PSSFlowConsumers of(PSSRun run) {
		return run.state(PSSFlowConsumers.class, PSSFlowConsumers::new);
	}

	/**
	 * Called when the solve of action is complete, before its post_solve: the solve is
	 * the last to give values to each flow object of action that it does not read
	 * unchanged, and the constraints of action on the objects of its inputs are kept. A
	 * solve that does not complete, as one that is taken back for another component
	 * context or another output to read, does not come here.
	 *
	 * @param action an action whose solve is complete
	 * @param member the constraints of the type of action that its solve applied
	 * @param with   the constraints of the with block of its traversal that its solve applied
	 */
	public void solved(PSSActionInst action, PSSConstraintList member, PSSConstraintList with) {
		List<PSSFlowRefInst> inputs = new ArrayList<PSSFlowRefInst>();
		for (PSSInst child : action.getInsts()) {
			if (!(child instanceof PSSFlowRefInst) || !(((PSSFlowRefInst) child).getVar() instanceof PSSStructInst))
				continue;
			PSSFlowRefInst ref = (PSSFlowRefInst) child;
			if (!ref.isFixed())
				m_last.put((PSSStructInst) ref.getVar(), action);
			if (!ref.isOutput())
				inputs.add(ref);
		}
		if (inputs.isEmpty())
			return;
		keep(action, inputs, member);
		keep(action, inputs, with);
	}

	/**
	 * Called when the scenario is complete, before its output is written: each kept
	 * constraint is checked on the object its input refers to then, whose values the
	 * output prints. A constraint whose action is the last to solve the object was
	 * applied by that solve, so it holds and is not evaluated.
	 */
	public void complete() {
		for (Kept k : m_kept) {
			if (!(k.input.getVar() instanceof PSSStructInst))
				continue;
			PSSActionInst later = m_last.get(k.input.getVar());
			if (later != null && later != k.consumer)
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
			+ k.input.getHierarchyId() + "' has values on which this constraint of '" + k.consumer.getHierarchyId() + "' ";
		try {
			for (int i = 0; i < k.own.size(); i++) {
				PSSVal v = k.own.get(i).toVal();
				if (!v.getText().equals(k.values.get(i).getText())) {
					written.add(k.own.get(i));
					now.add(v);
					k.own.get(i).assign(k.values.get(i));
				}
			}
			if (k.constraint.getExpression().eval(k.consumer).toBool())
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

	private void keep(PSSActionInst consumer, List<PSSFlowRefInst> inputs, PSSConstraintList list) {
		for (int i = 0; i < list.size(); i++) {
			PSSConstraint c = list.get(i);
			if (!(c instanceof PSSExpressionConstraint) || c instanceof PSSDefaultDisableConstraint)
				continue;
			Kept k = kept(consumer, inputs, (PSSExpressionConstraint) c);
			if (k != null)
				m_kept.add(k);
		}
	}

	/**
	 * The entry for c, a constraint of consumer, or null when c is not kept: when a path
	 * in it cannot be read without a call, reads no attribute of the object of an input
	 * or of more than one object, or reads an instance other than those and static
	 * constants and scalar instances of consumer. The paths are resolved as the solve of
	 * consumer has just resolved them, by PSSPathReads.resolve, which creates nothing: a
	 * path it does not resolve, as one that indexes a map, makes c not kept. A
	 * bit-select of an integer is resolved as a mark on the integer that the read of its
	 * value clears, so that read follows each resolution.
	 */
	private static Kept kept(PSSActionInst consumer, List<PSSFlowRefInst> inputs, PSSExpressionConstraint c) {
		List<PSSExpression> paths = PSSPathReads.paths(c.getExpression());
		if (paths == null)
			return null;
		PSSFlowRefInst input = null;
		Set<PSSInst> fields = Collections.newSetFromMap(new IdentityHashMap<PSSInst, Boolean>());
		for (PSSExpression p : paths) {
			List<PSSInst> insts;
			try {
				insts = PSSPathReads.resolve(p, consumer);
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
				PSSFlowRefInst on = inputOf(i, inputs);
				if (on != null) {
					if (input != null && input.getVar() != on.getVar())
						return null;
					if (input == null)
						input = on;
				} else if (i == null || isObject(i, inputs)) {
					return null;
				} else if (i instanceof PSSIScalarInst && (i.constOf() != null || i instanceof PSSEnumItemInst)) {
					continue; // a static constant is never written (18.1.1.1 b)), so its value needs no record
				} else {
					PSSInst field = ownField(i, consumer);
					if (field == null)
						return null;
					fields.add(field);
				}
			}
		}
		if (input == null)
			return null;
		List<PSSInst> own = new ArrayList<PSSInst>();
		for (PSSInst f : fields)
			scalars(f, own);
		List<PSSVal> values = new ArrayList<PSSVal>(own.size());
		for (PSSInst f : own)
			values.add(f.toVal());
		return new Kept(consumer, input, c, own, values);
	}

	/** The first of inputs whose object holds inst as an attribute, or null. */
	private static PSSFlowRefInst inputOf(PSSInst inst, List<PSSFlowRefInst> inputs) {
		if (inst == null)
			return null;
		for (PSSFlowRefInst in : inputs) {
			if (inst != in.getVar() && PSSDefault.isUnder(inst, in.getVar()))
				return in;
		}
		return null;
	}

	/** True when inst is the object of one of inputs. */
	private static boolean isObject(PSSInst inst, List<PSSFlowRefInst> inputs) {
		for (PSSFlowRefInst in : inputs) {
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
