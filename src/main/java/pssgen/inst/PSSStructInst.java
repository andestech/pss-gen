package pssgen.inst;

import java.util.*;

import pssgen.model.PSSRefModel;
import pssgen.model.PSSStructModel;
import pssgen.model.PSSTypeCategory;
import pssgen.solver.PSSFlowDefaults;
import pssgen.util.PSSMessage;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSVal;

public class PSSStructInst extends PSSInst implements PSSIAggregate {

	/**
	 * for a flow object: the input and output references bound to it, in the order they
	 * were bound; null when none
	 */
	private List<PSSFlowRefInst> m_references;

	/**
	 * for a flow object: the references that take part in the scenario and have been
	 * compared with each other (see PSSFlowDefaults.checkReferences), each with its
	 * defaults, or null when none is in effect through it; null when none
	 */
	private PSSFlowDefaults.Compared m_compared;

	/** for a flow object that a bind statement made: "file:line:col: " of the statement */
	private String m_bind_where;
	/** for a flow object that a bind statement made: the statement as written */
	private String m_bind_text;

	public PSSStructInst(String id, String type, PSSStructModel type_decl, boolean rand) {
		super(id, type, type_decl, rand);
	}

	/**
	 * Records that ref refers to this flow object; PSSFlowRefInst.bind keeps the record.
	 *
	 * @param ref a reference bound to this object
	 */
	void addReference(PSSFlowRefInst ref) {
		if (m_references == null)
			m_references = new ArrayList<PSSFlowRefInst>();
		m_references.add(ref);
	}

	/**
	 * A flow object has an empty id, so its path would show an empty element. It is
	 * named by its output reference, which every consumer shares, or else by the first
	 * reference bound to it.
	 */
	@Override
	public String getMessageId() {
		if ("".equals(getId()) && m_references != null && !m_references.isEmpty()) {
			for (PSSFlowRefInst r : m_references) {
				if (r.isOutput())
					return r.getHierarchyId();
			}
			return m_references.get(0).getHierarchyId();
		}
		return super.getMessageId();
	}

	/**
	 * Removes the record of addReference when ref is bound to another object or unbound.
	 *
	 * @param ref a reference that does not refer to this object
	 */
	void removeReference(PSSFlowRefInst ref) {
		if (m_references != null)
			m_references.remove(ref);
		if (m_compared != null)
			m_compared.remove(ref);
	}

	/**
	 * The references to this flow object that take part in the scenario and have been
	 * compared with each other, in the order they were compared, each with the defaults
	 * in effect through it, or null when none is. A reference leaves the record when it
	 * is bound to another object.
	 *
	 * @return the record, which the caller extends
	 */
	public PSSFlowDefaults.Compared getCompared() {
		if (m_compared == null)
			m_compared = new PSSFlowDefaults.Compared();
		return m_compared;
	}

	/**
	 * The input and output references bound to this flow object, of all actions,
	 * whether traversed or not.
	 *
	 * @return the references, in the order they were bound
	 */
	public List<PSSFlowRefInst> getReferences() {
		return m_references == null ? Collections.<PSSFlowRefInst>emptyList()
			: Collections.unmodifiableList(m_references);
	}

	/**
	 * Records the bind statement that made this flow object, which a message about its
	 * references quotes.
	 *
	 * @param where "file:line:col: " of the statement, or ""
	 * @param text  the statement as written
	 */
	public void setBindSource(String where, String text) {
		m_bind_where = where;
		m_bind_text = text;
	}

	/** @return "file:line:col: " of the bind statement that made this object, or null */
	public String getBindWhere() {
		return m_bind_where;
	}

	/** @return the bind statement that made this object, or null */
	public String getBindText() {
		return m_bind_text;
	}

	/**
	 * for a flow object that an equality constraint between references of one action
	 * made: it belongs to that traversal, and another traversal of the action handle does
	 * not share it
	 */
	private boolean m_of_traversal;

	/**
	 * Records whether this flow object belongs to the traversal whose equality constraint
	 * made it (see isOfTraversal).
	 *
	 * @param of_traversal false once a statement that names an action handle joins it
	 */
	public void setOfTraversal(boolean of_traversal) {
		m_of_traversal = of_traversal;
	}

	/**
	 * @return whether this flow object belongs to one traversal of an action: an equality
	 *         constraint between its references made it, and no bind statement or
	 *         constraint that names the action handle has joined it since
	 */
	public boolean isOfTraversal() {
		return m_of_traversal;
	}

	@Override
	public PSSStructModel getTypeModel() {
		return (PSSStructModel) super.getTypeModel();
	}

	public void randomize() {
		if (isRand()) {
			for (int i = 0; i < getInsts().size(); i++) {
				PSSInst inst = getInsts().get(i);
				inst.randomize();
			}
		}
	}

	@Override
	public void assign(PSSVal val) {
		if (!(val instanceof PSSRefVal)) {
			PSSMessage.Fatal("struct should be assigned by struct-type: < "
				+ val.getClass().getSimpleName() + " > = " + val.getText());
		}

		PSSInst val_inst = ((PSSRefVal)val).getInst();
		if (!(val_inst instanceof PSSStructInst)) {
			PSSMessage.Fatal("struct should be assigned by struct-type: < "
				+ val_inst.getClass().getSimpleName() + " > = ");
			val_inst.dump("");
		}

		// Assign elements one-by-one
		for (PSSInst val_elem : val_inst.getDescendants()) {
			// Truncate hierarchy path
			String[] elem_hierarchyId = val_elem.getHierarchyId().split("\\.");
			String elem_id = elem_hierarchyId[elem_hierarchyId.length-1];

			PSSInst target_elem = this.findChild(elem_id);
			if (target_elem != null) {
				target_elem.assign(val_elem.toVal());
			}
		}
	}

	@Override
	public PSSRefVal toVal() {
		return new PSSRefVal(new PSSRefModel(PSSTypeCategory.STRUCT), this);
	}

}
