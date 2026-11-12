package pssgen.model;

import java.util.*;

import pssgen.inst.PSSComponentInst;
import pssgen.inst.PSSInst;
import pssgen.proc.PSSExecBlock;
import pssgen.util.PSSLog;
import pssgen.util.PSSMessage;
import pssgen.util.PSSRun;

public class PSSComponentModel extends PSSModel {

	PSSComponentDataDeclListModel m_data_list;
	private ArrayList<PSSExecBlock> m_exec_list;

	public PSSComponentModel(String id) {
		super(id);
		m_data_list = new PSSComponentDataDeclListModel();
		m_exec_list = new ArrayList<PSSExecBlock>();
	}

	@Override
	public boolean isCompatible(PSSModel model) {
		if (model instanceof PSSComponentModel) {
			PSSComponentModel m = (PSSComponentModel) model;
			return m == model;
		}
		return false;
	}

	public void addComponentDataDecl(PSSComponentDataDeclModel data_decl) {
		m_data_list.add(data_decl);
	}

	public void addExecBlock(PSSExecBlock block, PSSLog log) {
		PSSExecKind kind = block.getKind();
		if (kind.equals(PSSExecKind.init_up) || kind.equals(PSSExecKind.init_down)) {
			m_exec_list.add(block);
			block.setParent(this);
		} else if (kind.equals(PSSExecKind.header) || kind.equals(PSSExecKind.declaration)
				|| kind.equals(PSSExecKind.body)) {
			PSSMessage.Error("ACTION", kind + " is only valid in action");
		} else if (kind.equals(PSSExecKind.pre_solve) || kind.equals(PSSExecKind.post_solve)) {
			PSSMessage.Error("ACTION", kind + " is only valid in action");
		} else if (kind.equals(PSSExecKind.run_start) || kind.equals(PSSExecKind.run_end)) {
			PSSMessage.Error("ACTION", kind + " is only valid in action");
		} else if (kind.equals(PSSExecKind.init)) {
			log.Warning("The exec kind " + kind + " is deprecated. Use " + PSSExecKind.init_up + " instead.");
			m_exec_list.add(block);
			block.setParent(this);
		}
	}

	@Override
	public PSSComponentInst declInst(boolean rand) {
		return (PSSComponentInst) super.declInst(rand);
	}

	@Override
	public PSSComponentInst declInst(String id, boolean rand) {
		return declInst(id, rand, null);
	}

	/**
	 * Declares a component instance and its fields. The instance gets the run before
	 * its fields are declared: their initializers may read a static constant whose
	 * initializer calls a function, which runs in the run.
	 */
	@Override
	public PSSComponentInst declInst(String id, boolean rand, PSSRun run) {
		PSSComponentInst comp = new PSSComponentInst(id, getId(), this);
		if (run != null)
			comp.setRun(run);

		// The enum items are declared first: a data field initializer may name one
		// (PSS 3.0 Sections 7.5.1 h), i)).
		declEnumInst(comp);
		m_data_list.declInst(comp);

		return comp;
	}

	@Override
	public void init_up(PSSInst inst) {
		for (int i = 0; i < m_exec_list.size(); i++) {
			PSSExecBlock block = m_exec_list.get(i);
			if (block.getKind().equals(PSSExecKind.init_up)) {
				block.eval(inst);
			}
		}
	}

	@Override
	public void init_down(PSSInst inst) {
		for (int i = 0; i < m_exec_list.size(); i++) {
			PSSExecBlock block = m_exec_list.get(i);
			if (block.getKind().equals(PSSExecKind.init_down)) {
				block.eval(inst);
			}
		}
	}

	@Override
	public void dump(String indent) {
		System.out.println(indent + "component " + getId() + "{");

		m_data_list.dump(indent + "\t");

		for (int i = 0; i < getChildren().size(); i++) {
			PSSModel node = getChildren().get(i);
			node.dump(indent + "\t");
		}
		System.out.println(indent + "}");
	}

	public final ArrayList<PSSExecBlock> getExecList() {
		return m_exec_list;
	}
}
