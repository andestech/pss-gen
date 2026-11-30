package pssgen.activity;

import java.util.*;

import pssgen.inst.PSSActionInst;
import pssgen.inst.PSSFlowRefInst;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSScope;
import pssgen.inst.PSSStructInst;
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
			// PSS 3.1 Section 11.9.1 a): "Reference fields that are bound shall be of the
			// same object type."
			if (dst_inst.getTypeModel() != src_inst.getTypeModel())
				PSSMessage.Error("PSS 3.1 Section 11.9.1", m_where
					+ "reference fields that are bound shall be of the same object type: '" + m_bind_id
					+ "' is of type '" + src_inst.getTypeModel().getId() + "' and '" + dst_id + "' of type '"
					+ dst_inst.getTypeModel().getId() + "': '" + m_text + "'");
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
		PSSFlowJoin rules = PSSFlowJoin.ofBind(m_where, m_text);
		List<PSSFlowRefInst> bound = new ArrayList<PSSFlowRefInst>();
		for (PSSFlowRefInst ref : operands) {
			for (PSSFlowRefInst other : bound)
				rules.rejectInputAndOutput(other, ref);
			bound.add(ref);
			for (PSSFlowRefInst r : PSSFlowJoin.traversalRefs(ref)) {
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
	 * brings the references bound with it: the objects the operands refer to become one
	 * (see PSSFlowJoin.join). The object then belongs to no single traversal, as the
	 * statement names the handles.
	 *
	 * @param action the action whose activity holds the statement
	 * @return the object, or null when it is not a struct instance
	 */
	private PSSStructInst join(PSSInst action_inst, PSSActionInst action, List<PSSFlowRefInst> operands) {
		List<PSSFlowRefInst> refs = new ArrayList<PSSFlowRefInst>();
		for (PSSFlowRefInst ref : operands)
			refs.addAll(PSSFlowJoin.traversalRefs(ref));
		PSSStructInst object = PSSFlowJoin.ofBind(m_where, m_text).join(action_inst, action, refs, action);
		if (object != null)
			object.setOfTraversal(false);
		return object;
	}

	/** The action whose activity holds a statement evaluated in scope: scope or an instance above it. */
	private static PSSActionInst enclosingAction(PSSInst scope) {
		for (PSSInst x = scope; x != null; x = x.getParent()) {
			if (x instanceof PSSActionInst)
				return (PSSActionInst) x;
		}
		return null;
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
