package pssgen.inst;

import java.util.ArrayList;
import java.util.List;

import pssgen.model.PSSModel;
import pssgen.model.PSSRefModel;
import pssgen.model.PSSTypeCategory;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSVal;

public class PSSComponentInst extends PSSInst implements PSSIScope {

	public PSSComponentInst(String id, String type_name, PSSModel type_model) {
		super(id, type_name, type_model, false);
	}

	@Override
	public boolean isComponent() {
		return true;
	}

	@Override
	public PSSInst getComponentInst() {
		return this;
	}

	@Override
	public void init_up() {
		PSSModel comp = getTypeModel();
		for (PSSInst inst : subcomponents())
			inst.init_up();
		comp.init_up(this);
	}

	@Override
	public void init_down() {
		PSSModel comp = getTypeModel();
		comp.init_down(this);
		for (PSSInst inst : subcomponents())
			inst.init_down();
	}

	/**
	 * The component instances directly below this one, in declaration order: its
	 * component fields and the elements of its component arrays, which are components of
	 * the tree as well (PSS 3.1 Section 9.1.4). The elements of an array come in index
	 * order, which the LRM leaves open.
	 *
	 * @return the subcomponents of this component
	 */
	private List<PSSInst> subcomponents() {
		List<PSSInst> res = new ArrayList<>();
		for (PSSInst inst : getInsts())
			collectComponents(inst, res);
		return res;
	}

	private static void collectComponents(PSSInst inst, List<PSSInst> res) {
		if (inst.isComponent())
			res.add(inst);
		else if (inst instanceof PSSArrayInst)
			for (PSSInst e : ((PSSArrayInst) inst).elements())
				collectComponents(e, res);
	}

	@Override
	public PSSVal toVal() {
		// A component instance may be evaluated in an expression as a constraint.
		return new PSSRefVal(new PSSRefModel(PSSTypeCategory.COMPONENT), this);
	}

}
