package pssgen.inst;

import pssgen.model.PSSEntityRefModel;
import pssgen.model.PSSModel;
import pssgen.util.PSSMessage;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSVal;

/**
 * A field or variable of a component reference type {@code ref C} (PSS 3.1 Section 7.10).
 * It refers to a component instance of type C, or to none (null), and an assignment makes
 * it refer to another one (Section 8.3). It is not a part of the component tree and is
 * not a traversal context (Section 9.1.5.3), and nothing draws its value.
 */
public class PSSEntityRefInst extends PSSRefInst {

    /**
     * Constructs a reference that refers to no entity, the default of a reference
     * variable (PSS 3.1 Section 7.10.1 d)).
     *
     * @param id    the name of the reference
     * @param model the reference type
     */
    public PSSEntityRefInst(String id, PSSEntityRefModel model) {
        super(id, model);
        m_ref = new PSSRefVal(model, null);
    }

    @Override
    public PSSEntityRefModel getTypeModel() {
        return (PSSEntityRefModel) super.getTypeModel();
    }

    /**
     * Makes this reference refer to the entity of val (PSS 3.1 Section 8.3): null, a
     * reference of the same type, or an instance path to a component of that type.
     * Component inheritance is not supported, so no derived type stands for the type.
     */
    @Override
    public void assign(PSSVal val) {
        PSSModel type = getTypeModel().entityType();
        // A reference of another reference type is of no type this one takes, also when it
        // is null.
        boolean typed = val instanceof PSSRefVal && val.getTypeModel() instanceof PSSEntityRefModel;
        if (typed && ((PSSEntityRefModel) val.getTypeModel()).entityType() != type) {
            PSSMessage.Error("PSS 3.1 Section 8.3", "The reference '" + name() + "' of type '"
                    + getTypeModel().getId() + "' is assigned the reference " + val.getText() + " of type '"
                    + val.getTypeModel().getId() + "'; " + RULE);
        }
        if (PSSRefVal.isNull(val)) {
            m_ref = new PSSRefVal(getTypeModel(), null);
            return;
        }
        PSSInst target = val instanceof PSSRefVal ? referent(((PSSRefVal) val).getInst()) : null;
        if (target instanceof PSSComponentInst && type != null && target.getTypeModel() == type) {
            m_ref = new PSSRefVal(getTypeModel(), target);
            return;
        }
        String given = target instanceof PSSComponentInst
                ? "the component '" + target.componentPath() + "' of type '" + target.getTypeModel().getId() + "'"
                : target != null ? "'" + target.componentPath() + "', which is no component"
                        : "the value " + val.getText();
        PSSMessage.Error("PSS 3.1 Section 8.3", "The reference '" + name() + "' of type '"
                + getTypeModel().getId() + "' is assigned " + given + "; " + RULE);
    }

    /** The name of this reference in a message: its path for a component field. */
    private String name() {
        return getParent() instanceof PSSComponentInst ? componentPath() : getId();
    }

    /** The rule of PSS 3.1 Section 8.3 on the right-hand side of a reference assignment. */
    private static final String RULE =
            "a reference is assigned a reference or an instance path of the same component type, or null";

    /** The instance inst refers to when it is a reference itself, else inst. */
    private static PSSInst referent(PSSInst inst) {
        while (inst instanceof PSSRefInst) {
            PSSInst next = ((PSSRefInst) inst).referenceOrNull();
            if (next == null || next == inst)
                break;
            inst = next;
        }
        return inst;
    }

    /** A reference is no component of the tree (PSS 3.1 Section 9.1.5.3). */
    @Override
    public boolean isComponent() {
        return false;
    }

    /** A reference is not random (PSS 3.1 Section 7.1): a solve keeps it. */
    @Override
    public void randomize() {
    }
}
