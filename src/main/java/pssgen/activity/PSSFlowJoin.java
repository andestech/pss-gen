package pssgen.activity;

import java.util.*;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSStructInst;
import pssgen.model.PSSModel;
import pssgen.model.PSSStructKind;
import pssgen.model.PSSStructModel;
import pssgen.util.PSSMessage;

/**
 * Makes flow object references refer to one object, as a statement that states they do:
 * a bind statement (PSS 3.1 Section 11.9) or an equality constraint between references
 * (8.5.3: true when both refer to the same entity). The messages name the statement.
 */
final class PSSFlowJoin {
	/** "file:line:col: " of the statement, or "" */
	private final String m_where;
	/** the statement as written, without white space */
	private final String m_text;
	/** what the statement is called in a message: "bind" or "equality" */
	private final String m_noun;
	/** the statement and the section in the message of a move of a solved reference */
	private final String m_move;
	/** whether the statement is a bind statement, whose outputs decide inputs (see decidesInputs) */
	private final boolean m_bind;

	private PSSFlowJoin(String where, String text, String noun, String move, boolean bind) {
		m_where = where;
		m_text = text;
		m_noun = noun;
		m_move = move;
		m_bind = bind;
	}

	/** The join of a bind statement. */
	static PSSFlowJoin ofBind(String where, String text) {
		return new PSSFlowJoin(where, text, "bind", "bind that moves '%s', a reference of an action already solved,"
			+ " to another flow object (PSS 3.1 Section 11.9)", true);
	}

	/** The join of an equality constraint between two references. */
	static PSSFlowJoin ofEquality(String where, String text) {
		return new PSSFlowJoin(where, text, "equality", "equality constraint that moves '%s', a reference of an"
			+ " action already solved, to another flow object (PSS 3.1 Section 8.5.3)", false);
	}

	/**
	 * Makes refs refer to one object. A reference that an earlier statement bound brings
	 * the references bound with it: the objects the references refer to become one. The
	 * object kept is the first with a producer, else the first, else a new one, which
	 * scope holds; references already on it are not bound again, so they keep their place
	 * among its references.
	 *
	 * @param scope   the instance that holds a new object
	 * @param holder  the action whose activity or constraint holds the statement, by which
	 *                the references are named
	 * @param refs    the references, in the order the statement lists them
	 * @param outside the action whose references and those of the other traversals of its
	 *                handle are on an object of the statement only through a hierarchical
	 *                bind, or null
	 * @return the object, or null when it is not a struct instance
	 */
	PSSStructInst join(PSSInst scope, PSSActionInst holder, List<PSSFlowRefInst> refs, PSSActionInst outside) {
		Set<PSSInst> objects = new LinkedHashSet<PSSInst>();
		for (PSSFlowRefInst r : refs) {
			if (r.getVar() != null)
				objects.add(r.getVar());
		}
		PSSInst keep = null;
		for (PSSInst o : objects) {
			if (keep == null || (!hasProducer(keep) && hasProducer(o)))
				keep = o;
		}
		PSSStructInst object = null;
		if (keep == null) {
			keep = refs.get(0).getTypeModel().declInst("", true);
			scope.addInst(keep);
			if (keep instanceof PSSStructInst) {
				object = (PSSStructInst) keep;
				object.setBindSource(m_where, m_text);
			}
		} else if (keep instanceof PSSStructInst) {
			object = (PSSStructInst) keep;
		}
		// a move of a reference of a solved action is a limit of PSSGen, not of the model,
		// so it is reported only when the statement breaks no rule of 9.3.1.1, which the
		// checks below decide on the joined object
		String moved = null;
		for (PSSInst o : objects) {
			if (o == keep || moved != null)
				continue;
			// within one object, the references the statement lists are checked first, so
			// that a listed reference of that object is named when it would move
			for (PSSFlowRefInst r : refs) {
				if (moved == null && r.getVar() == o)
					moved = solvedMove(r, holder, outside);
			}
			if (o instanceof PSSStructInst) {
				for (PSSFlowRefInst r : ((PSSStructInst) o).getReferences()) {
					if (moved == null)
						moved = solvedMove(r, holder, outside);
				}
			}
		}
		for (PSSInst o : objects) {
			if (o != keep && o instanceof PSSStructInst) {
				for (PSSFlowRefInst r : new ArrayList<PSSFlowRefInst>(((PSSStructInst) o).getReferences()))
					attach(r, keep);
			}
		}
		for (PSSFlowRefInst r : refs) {
			attach(r, keep);
			if (m_bind)
				r.setNamedByBind();
		}
		if (object != null) {
			List<PSSFlowRefInst> all = object.getReferences();
			for (int i = 0; i < all.size(); i++) {
				for (int j = i + 1; j < all.size(); j++)
					rejectInputAndOutput(all.get(i), all.get(j));
			}
			rejectTwoProducers(object, holder, outside);
		}
		if (moved != null)
			PSSMessage.Error("UNSUPPORTED", moved);
		return object;
	}

	/**
	 * The message that stops the run when r, which the statement moves from the object it
	 * refers to onto another one, is a reference of a sub-action that is traversed. A
	 * sub-action is traversed while the activity is evaluated only where an activity
	 * statement reads a value, and a traversed sub-action is solved: that solve, and the
	 * post_solve and the templates that read r, took the values of the object r leaves,
	 * and no later solve applies the defaults through r to the object r moves to (PSS 3.1
	 * Section 13.1.11 h)). A reference that refers to no object is attached, not moved,
	 * and is not checked: its action has not been solved, since a sub-action with an
	 * unbound reference is not solved before the activity is evaluated. The stop does not
	 * depend on the constraints or the defaults of that action: the values of the object
	 * kept were solved without them. A reference of outside or of another traversal of
	 * its handle is not checked: outside is traversed while its activity is evaluated, and
	 * such a reference is on an object of the activity only through a hierarchical bind,
	 * which binds that reference of every traversal of the handle and records the error
	 * that stops the run once the activity is evaluated.
	 *
	 * @param r       the reference that moves
	 * @param holder  the action that holds the statement
	 * @param outside see join
	 * @return the message, or null when r is a reference of a traversal of the handle of
	 *         outside or its action is not traversed
	 */
	private String solvedMove(PSSFlowRefInst r, PSSActionInst holder, PSSActionInst outside) {
		if (ofHandle(r, outside) || !(r.getParent() instanceof PSSActionInst) || !r.getParent().isTraversed())
			return null;
		return m_where + PSSMessage.unsupported(String.format(m_move, name(r, holder)), m_text);
	}

	private void attach(PSSFlowRefInst r, PSSInst object) {
		if (r.getVar() == object)
			return;
		r.bind(object);
		r.setBindSource(m_where, m_text);
	}

	/** Whether a reference to object is an output: the object has its producer. */
	static boolean hasProducer(PSSInst object) {
		if (object instanceof PSSStructInst) {
			for (PSSFlowRefInst r : ((PSSStructInst) object).getReferences()) {
				if (r.isOutput())
					return true;
			}
		}
		return false;
	}

	/**
	 * Whether an output of object decides the inputs that refer to it (see decidesInputs).
	 */
	static boolean hasDecidingOutput(PSSInst object) {
		if (object instanceof PSSStructInst) {
			for (PSSFlowRefInst r : ((PSSStructInst) object).getReferences()) {
				if (r.isOutput() && decidesInputs(r))
					return true;
			}
		}
		return false;
	}

	/**
	 * Whether output, a reference of object, decides the inputs that refer to object, so
	 * that they need no output to read and no inferred action. PSS 3.1 Section 14.1 a):
	 * an input needs one when it is not explicitly bound to an output, and the output of
	 * an action that takes no part in the scenario, as that of a handle that no traversal
	 * statement reaches or one in a select branch that is not chosen, is not produced
	 * (9.3.1.1 d)). An output that a bind statement names decides the inputs on its object
	 * all the same, whether or not its action takes part: models rely on a bind to an
	 * output of a handle that is not traversed to give the consumer its object without
	 * an inferred action, the consumer being the first to solve it; a handle traversed
	 * behind the consumer stops the run there (see PSSTraversalList.start). The rule of
	 * 14.1 a) thus holds only for an output that equality constraints alone put on the
	 * object, and an object on which a bind statement names an output keeps that output
	 * as its producer.
	 */
	static boolean decidesInputs(PSSFlowRefInst output) {
		return output.isNamedByBind() || takesPart(output);
	}

	/** Whether r is a reference of an action that takes part in the scenario (see PSSActionInst.isInScenario). */
	static boolean takesPart(PSSFlowRefInst r) {
		return r.getParent() instanceof PSSActionInst && ((PSSActionInst) r.getParent()).isInScenario();
	}

	/**
	 * PSS 3.1 Section 9.3.1.1 d): a buffer object is the output of exactly one action.
	 * The traversals of one action handle are one producer, as is one sub-action handle
	 * of the traversals of a compound action's handle (PSSActionInst.isSameHandlePath):
	 * a bind statement names the handle, and each traversal outputs the object again. An
	 * output of outside or of
	 * another traversal of its handle is not a second producer in the activity of
	 * outside: it is on an object of the activity only through a hierarchical bind, which
	 * delegates it to the sub-action output that produces the object (PSS 3.1 Section
	 * 11.10), or records the error that stops the run once the activity is evaluated.
	 */
	private void rejectTwoProducers(PSSStructInst object, PSSActionInst holder, PSSActionInst outside) {
		PSSModel type = object.getTypeModel();
		if (!(type instanceof PSSStructModel) || ((PSSStructModel) type).getStructKind() != PSSStructKind.BUFFER)
			return;
		PSSFlowRefInst first = null;
		for (PSSFlowRefInst r : object.getReferences()) {
			if (!r.isOutput() || ofHandle(r, outside))
				continue;
			if (first == null) {
				first = r;
				continue;
			}
			if (first.getParent() instanceof PSSActionInst
					&& ((PSSActionInst) first.getParent()).isSameHandlePath(asAction(r.getParent())))
				continue;
			PSSMessage.Error("PSS 3.1 Section 9.3.1.1", m_where + "a buffer object shall be the output of exactly"
				+ " one action: the " + m_noun + " makes '" + name(first, holder) + "' and '" + name(r, holder)
				+ "' one object: '" + m_text + "'");
		}
	}

	/** Whether r is a reference of action or of another traversal of the handle of action. */
	private static boolean ofHandle(PSSFlowRefInst r, PSSActionInst action) {
		return action != null && action.isTraversalOfSameHandle(asAction(r.getParent()));
	}

	private static PSSActionInst asAction(PSSInst inst) {
		return inst instanceof PSSActionInst ? (PSSActionInst) inst : null;
	}

	private static String name(PSSFlowRefInst r, PSSActionInst holder) {
		return pssgen.solver.PSSFlowDefaults.name(r, holder);
	}

	/**
	 * PSS 3.1 Section 9.3.1.1 f): an action may not have the same buffer object as both
	 * an input and an output, which a statement that makes its input and its own output
	 * refer to one object would make.
	 */
	void rejectInputAndOutput(PSSFlowRefInst a, PSSFlowRefInst b) {
		if (a.getParent() != b.getParent() || a.isOutput() == b.isOutput())
			return;
		PSSModel type = a.getTypeModel();
		if (!(type instanceof PSSStructModel) || ((PSSStructModel) type).getStructKind() != PSSStructKind.BUFFER)
			return;
		PSSFlowRefInst input = a.isOutput() ? b : a;
		PSSFlowRefInst output = a.isOutput() ? a : b;
		PSSMessage.Error("PSS 3.1 Section 9.3.1.1", m_where + "an action may not have the same buffer object as"
				+ " both an input and an output: the " + m_noun + " makes '" + input.getId() + "' and '"
				+ output.getId() + "' of '" + a.getParent().getId() + "' one object: '" + m_text + "'");
	}

	/**
	 * ref and the same reference of every traversal instance its action handle has
	 * recorded, in the order the traversals were recorded: a statement that names a
	 * sub-action handle names each traversal of it.
	 *
	 * @param ref a flow object reference of an action
	 * @return the references
	 */
	static List<PSSFlowRefInst> traversalRefs(PSSFlowRefInst ref) {
		List<PSSFlowRefInst> out = new ArrayList<PSSFlowRefInst>();
		if (ref.getParent() instanceof PSSActionInst) {
			for (PSSActionInst t : ((PSSActionInst) ref.getParent()).getTraversals()) {
				PSSInst r = t.findInstanceUnder(ref.getId());
				if (r instanceof PSSFlowRefInst && !out.contains(r))
					out.add((PSSFlowRefInst) r);
			}
		}
		if (!out.contains(ref))
			out.add(0, ref);
		return out;
	}
}
