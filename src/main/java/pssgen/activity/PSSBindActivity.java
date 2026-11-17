package pssgen.activity;

import java.util.*;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSScope;
import pssgen.inst.PSSStructInst;
import pssgen.model.PSSModel;
import pssgen.model.PSSStructKind;
import pssgen.model.PSSStructModel;
import pssgen.solver.PSSFlowDefaults;
import pssgen.util.PSSMessage;

public class PSSBindActivity extends PSSActivity {

	String m_bind_id;
	private ArrayList<String> m_items;
	/** "file:line:col: " of the bind statement, or "" for one parsed from no file */
	private transient String m_where = "";
	/** the bind statement as written, without white space */
	private transient String m_text;


	public PSSBindActivity(String bind_id) {
		m_bind_id = bind_id;
		m_items = new ArrayList<String>();
	}

	/**
	 * Sets the source of this bind statement, which an error message quotes.
	 *
	 * @param where "file:line:col: " of the statement, or "" for one parsed from no file
	 * @param text  the statement as written, without white space
	 */
	public void setSource(String where, String text) {
		m_where = where;
		m_text = text;
	}

	public void addBindItem(String item) {
		m_items.add(item);
	}

	public void evalActivity(PSSInst action_inst) {
		PSSActionInst action = enclosingAction(action_inst);
		// every evaluation of an activity starts at the traversal of an action
		// (PSSActionModel.traverse), which is above the statement
		if (action == null)
			PSSMessage.Fatal("bind statement evaluated outside an action: " + m_text);

		PSSFlowRefInst src_inst = (PSSFlowRefInst) action_inst.findInstance(m_bind_id, PSSScope.Context.FLOW_REF);
		if (src_inst == null) {
			PSSMessage.Error("BIND-0001", "Cannot find source instance'" + m_bind_id + "'");
		}
		src_inst.rejectUnsupportedKind();
		List<PSSFlowRefInst> operands = new ArrayList<PSSFlowRefInst>();
		operands.add(src_inst);
		for (int i=0; i<m_items.size(); i++) {
			String dst_id = m_items.get(i);
			PSSFlowRefInst dst_inst = (PSSFlowRefInst) action_inst.findInstance(dst_id, PSSScope.Context.FLOW_REF);
			if (dst_inst == null) {
				PSSMessage.Error("BIND-0002", "Cannot find destination instance'" + dst_id + "'");
			}
			dst_inst.rejectUnsupportedKind();
			operands.add(dst_inst);
		}

		PSSStructInst object = isHierarchical(action, operands)
			? bindHierarchical(action_inst, action, operands)
			: join(action_inst, action, operands);

		// PSS 3.1 Section 13.1.11 h): references whose defaults contradict cannot refer
		// to one object, which the bind makes them, whether or not they are traversed. The
		// defaults of a reference include the with block of its traversal, which a traversal
		// statement behind the bind attaches, so they are compared when the evaluation of
		// the activity is complete (PSSFlowDefaults.checkBinds).
		if (object != null)
			action.addBoundObject(object);
	}

	/** Whether an operand is a reference of action itself, which makes the bind hierarchical (PSS 3.1 Section 11.10). */
	private static boolean isHierarchical(PSSActionInst action, List<PSSFlowRefInst> operands) {
		for (PSSFlowRefInst ref : operands) {
			if (ref.getParent() == action)
				return true;
		}
		return false;
	}

	/**
	 * Binds the operands of a hierarchical bind to a new object of their own, and records
	 * the error that stops the run. The compound's reference is not joined with the
	 * object it already refers to: that object has the outer producer or consumer, so a
	 * join would make a delegated output a second producer, and the defaults of the
	 * operands are compared among themselves, with this statement.
	 *
	 * @return the object, or null when it is not a struct instance
	 */
	private PSSStructInst bindHierarchical(PSSInst action_inst, PSSActionInst action, List<PSSFlowRefInst> operands) {
		PSSInst flowobj = operands.get(0).getTypeModel().declInst("", true);
		action_inst.addInst(flowobj);
		List<PSSFlowRefInst> bound = new ArrayList<PSSFlowRefInst>();
		for (PSSFlowRefInst ref : operands) {
			for (PSSFlowRefInst other : bound)
				rejectInputAndOutput(other, ref);
			bound.add(ref);
			for (PSSFlowRefInst r : traversalRefs(ref)) {
				r.bind(flowobj);
				r.setBindSource(m_where, m_text);
			}
		}
		recordHierarchical(action, operands);
		if (!(flowobj instanceof PSSStructInst))
			return null;
		PSSStructInst object = (PSSStructInst) flowobj;
		object.setBindSource(m_where, m_text);
		return object;
	}

	/**
	 * Records on action the error for a hierarchical bind. PSS 3.1 Section 11.10: the
	 * compound action's reference is the first operand, and a sub-action reference bound
	 * to it has its direction. Every other form, delegation to a sub-action, gives a flow
	 * that is not implemented.
	 */
	private void recordHierarchical(PSSActionInst action, List<PSSFlowRefInst> operands) {
		PSSFlowRefInst own = operands.get(0);
		// a second reference of the compound written after its first one is a form the
		// rules do not name, reported as unsupported below
		for (int i = 1; i < operands.size() && own.getParent() != action; i++) {
			PSSFlowRefInst ref = operands.get(i);
			if (ref.getParent() == action) {
				action.recordHierarchicalBind("PSS 3.1 Section 11.10", m_where + "the compound action's input/output"
					+ " shall be the first argument to the bind statement: '" + PSSFlowDefaults.name(ref, action)
					+ "' is not: '" + m_text + "'");
				return;
			}
		}
		for (int i = 1; i < operands.size(); i++) {
			PSSFlowRefInst ref = operands.get(i);
			if (ref.getParent() == action || ref.isOutput() == own.isOutput())
				continue;
			String sub = "'" + PSSFlowDefaults.name(ref, action) + "'";
			String mine = "'" + PSSFlowDefaults.name(own, action) + "'";
			action.recordHierarchicalBind("PSS 3.1 Section 11.10", m_where + (own.isOutput()
				? "no other sub-action in the compound action's activity may have an input explicitly hierarchically"
					+ " bound to the compound action's buffer output object: the bind binds input " + sub
					+ " to output " + mine
				: "no sub-action in the compound action's activity may have an output that is explicitly"
					+ " hierarchically bound to the compound action's input object: the bind binds output " + sub
					+ " to input " + mine)
				+ ": '" + m_text + "'");
			return;
		}
		action.recordHierarchicalBind("UNSUPPORTED", m_where
			+ PSSMessage.unsupported("hierarchical flow object binding (PSS 3.1 Section 11.10)", m_text));
	}

	/**
	 * Makes the operands, and the same references of every traversal of their action
	 * handles, refer to one object. PSS 3.1 Section 11.9: a bind statement states that
	 * the fields reference the same object, so a reference that an earlier statement bound
	 * brings the references bound with it: the objects the operands refer to become one.
	 * The object kept is the first with a producer, else the first; references already on
	 * it are not bound again, so they keep their place among its references.
	 *
	 * @param action the action whose activity holds the statement
	 * @return the object, or null when it is not a struct instance
	 */
	private PSSStructInst join(PSSInst action_inst, PSSActionInst action, List<PSSFlowRefInst> operands) {
		List<PSSFlowRefInst> refs = new ArrayList<PSSFlowRefInst>();
		for (PSSFlowRefInst ref : operands)
			refs.addAll(traversalRefs(ref));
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
			keep = operands.get(0).getTypeModel().declInst("", true);
			action_inst.addInst(keep);
			if (keep instanceof PSSStructInst) {
				object = (PSSStructInst) keep;
				object.setBindSource(m_where, m_text);
			}
		} else if (keep instanceof PSSStructInst) {
			object = (PSSStructInst) keep;
		}
		// a move of a reference of a solved action is a limit of PSSGen, not of the model,
		// so it is reported only when the bind breaks no rule of 9.3.1.1, which the checks
		// below decide on the joined object
		String moved = null;
		for (PSSInst o : objects) {
			if (o == keep || moved != null)
				continue;
			// within one object, the references the bind lists are checked first, so that a
			// listed reference of that object is named when it would move
			PSSFlowRefInst listed = null;
			for (PSSFlowRefInst r : refs) {
				if (r.getVar() == o) {
					if (moved == null)
						moved = solvedMove(r, null, action);
					if (listed == null)
						listed = r;
				}
			}
			if (o instanceof PSSStructInst) {
				for (PSSFlowRefInst r : ((PSSStructInst) o).getReferences()) {
					if (moved == null)
						moved = solvedMove(r, refs.contains(r) ? null : listed, action);
				}
			}
		}
		for (PSSInst o : objects) {
			if (o != keep && o instanceof PSSStructInst) {
				for (PSSFlowRefInst r : new ArrayList<PSSFlowRefInst>(((PSSStructInst) o).getReferences()))
					attach(r, keep);
			}
		}
		for (PSSFlowRefInst r : refs)
			attach(r, keep);
		if (object != null) {
			List<PSSFlowRefInst> all = object.getReferences();
			for (int i = 0; i < all.size(); i++) {
				for (int j = i + 1; j < all.size(); j++)
					rejectInputAndOutput(all.get(i), all.get(j));
			}
			rejectTwoProducers(object, action);
		}
		if (moved != null)
			PSSMessage.Error("UNSUPPORTED", moved);
		return object;
	}

	/**
	 * The message that stops the run when r, which the bind moves from the object it
	 * refers to onto another one, is a reference of a sub-action that is traversed.
	 * Traversal solves an action before it evaluates the activity that holds a bind, so
	 * such an action is solved: that solve, and the post_solve and the templates that read
	 * r, took the values of the object r leaves, and no later solve applies the defaults
	 * through r to the object r moves to (PSS 3.1 Section 13.1.11 h)). A reference that
	 * refers to no object is attached, not moved, and is not checked: its action has not
	 * been solved, since a sub-action with an unbound reference is not solved before the
	 * activity is evaluated. The stop does not depend on the constraints or the defaults of
	 * that action: the values of the object kept were solved without them. A reference of
	 * holder or of another traversal of its handle is not checked: holder is traversed
	 * while its activity is evaluated, and such a reference is on an object of the
	 * activity only through a hierarchical bind, which binds that reference of every
	 * traversal of the handle and records the error that stops the run once the activity
	 * is evaluated.
	 *
	 * @param r      the reference that moves
	 * @param via    a reference the bind lists that is on the object of r, when r is not
	 *               one the bind lists; null otherwise
	 * @param holder the action whose activity holds the statement
	 * @return the message, or null when r is a reference of a traversal of the handle of
	 *         holder or its action is not traversed
	 */
	private String solvedMove(PSSFlowRefInst r, PSSFlowRefInst via, PSSActionInst holder) {
		if (ofHolder(r, holder) || !(r.getParent() instanceof PSSActionInst) || !r.getParent().isTraversed())
			return null;
		String on = via == null ? "" : " (on the object of '" + PSSFlowDefaults.name(via, holder) + "')";
		return m_where + PSSMessage.unsupported("bind that moves '"
			+ PSSFlowDefaults.name(r, holder) + "'" + on + ", a reference of an action already solved, to another"
			+ " flow object (PSS 3.1 Section 11.9)", m_text);
	}

	private void attach(PSSFlowRefInst r, PSSInst object) {
		if (r.getVar() == object)
			return;
		r.bind(object);
		r.setBindSource(m_where, m_text);
	}

	private static boolean hasProducer(PSSInst object) {
		if (object instanceof PSSStructInst) {
			for (PSSFlowRefInst r : ((PSSStructInst) object).getReferences()) {
				if (r.isOutput())
					return true;
			}
		}
		return false;
	}

	/**
	 * PSS 3.1 Section 9.3.1.1 d): a buffer object is the output of exactly one action.
	 * The traversals of one action handle are one producer: a bind statement names the
	 * handle, and each traversal outputs the object again. An output of holder or of
	 * another traversal of its handle is not a second producer in the activity of holder:
	 * it is on an object of the activity only through a hierarchical bind, which delegates
	 * it to the sub-action output that produces the object (PSS 3.1 Section 11.10), or
	 * records the error that stops the run once the activity is evaluated.
	 */
	private void rejectTwoProducers(PSSStructInst object, PSSActionInst holder) {
		PSSModel type = object.getTypeModel();
		if (!(type instanceof PSSStructModel) || ((PSSStructModel) type).getStructKind() != PSSStructKind.BUFFER)
			return;
		PSSFlowRefInst first = null;
		for (PSSFlowRefInst r : object.getReferences()) {
			if (!r.isOutput() || ofHolder(r, holder))
				continue;
			if (first == null) {
				first = r;
				continue;
			}
			if (first.getParent() instanceof PSSActionInst
					&& ((PSSActionInst) first.getParent()).isTraversalOfSameHandle(asAction(r.getParent())))
				continue;
			PSSMessage.Error("PSS 3.1 Section 9.3.1.1", m_where + "a buffer object shall be the output of exactly"
				+ " one action: the bind makes '" + PSSFlowDefaults.name(first, holder) + "' and '"
				+ PSSFlowDefaults.name(r, holder) + "' one object: '" + m_text + "'");
		}
	}

	/** Whether r is a reference of holder or of another traversal of the handle of holder. */
	private static boolean ofHolder(PSSFlowRefInst r, PSSActionInst holder) {
		return holder.isTraversalOfSameHandle(asAction(r.getParent()));
	}

	private static PSSActionInst asAction(PSSInst inst) {
		return inst instanceof PSSActionInst ? (PSSActionInst) inst : null;
	}

	/** The action whose activity holds a statement evaluated in scope: scope or an instance above it. */
	private static PSSActionInst enclosingAction(PSSInst scope) {
		for (PSSInst x = scope; x != null; x = x.getParent()) {
			if (x instanceof PSSActionInst)
				return (PSSActionInst) x;
		}
		return null;
	}

	/**
	 * PSS 3.1 Section 9.3.1.1 f): an action may not have the same buffer object as both
	 * an input and an output, which a bind of its input to its own output would make.
	 */
	private void rejectInputAndOutput(PSSFlowRefInst a, PSSFlowRefInst b) {
		if (a.getParent() != b.getParent() || a.isOutput() == b.isOutput())
			return;
		PSSModel type = a.getTypeModel();
		if (!(type instanceof PSSStructModel) || ((PSSStructModel) type).getStructKind() != PSSStructKind.BUFFER)
			return;
		PSSFlowRefInst input = a.isOutput() ? b : a;
		PSSFlowRefInst output = a.isOutput() ? a : b;
		PSSMessage.Error("PSS 3.1 Section 9.3.1.1", m_where + "an action may not have the same buffer object as"
				+ " both an input and an output: the bind makes '" + input.getId() + "' and '" + output.getId()
				+ "' of '" + a.getParent().getId() + "' one object: '" + m_text + "'");
	}

	/**
	 * ref and the same reference of every traversal instance its action handle has
	 * recorded, in the order the traversals were recorded: a bind statement names the
	 * handle, which each traversal of it shares.
	 *
	 * @param ref a flow object reference of an action
	 * @return the references
	 */
	private static List<PSSFlowRefInst> traversalRefs(PSSFlowRefInst ref) {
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

	public void dump (String indent) {

		for (int i=0; i<m_items.size(); i++) {
			String item = m_items.get(i);
			System.out.println(indent + "bind " +  m_bind_id + " " + item);
		}
	}

	public final ArrayList<String> getItems() {
		return m_items;
	}
}
