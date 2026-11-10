package pssgen.inst;

import java.util.*;

import pssgen.model.PSSRefModel;
import pssgen.model.PSSStructModel;
import pssgen.model.PSSTypeCategory;
import pssgen.util.PSSMessage;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSVal;

public class PSSStructInst extends PSSInst implements PSSIAggregate {

	/**
	 * for a flow object: the attributes under it whose type default constraints an
	 * action has overridden or disabled; null when none
	 */
	private Set<PSSInst> m_released_defaults;

	public PSSStructInst(String id, String type, PSSStructModel type_decl, boolean rand) {
		super(id, type, type_decl, rand);
	}

	/**
	 * Records that an action has overridden or disabled the default constraints that
	 * the type of this flow object, or of a struct in it, puts on an attribute (PSS 2.0
	 * Section 17.1.10 d) 1). Each action that refers to the object is solved on its own,
	 * so the record keeps the other actions from applying those defaults again.
	 *
	 * @param attribute a scalar attribute under this flow object
	 */
	public void releaseDefault(PSSInst attribute) {
		if (m_released_defaults == null)
			m_released_defaults = Collections.newSetFromMap(new IdentityHashMap<PSSInst, Boolean>());
		m_released_defaults.add(attribute);
	}

	/**
	 * @param attribute a scalar attribute under this flow object
	 * @return {@code true} if {@link #releaseDefault} has recorded the attribute
	 */
	public boolean isDefaultReleased(PSSInst attribute) {
		return m_released_defaults != null && m_released_defaults.contains(attribute);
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
