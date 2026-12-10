package pssgen.model;

import pssgen.inst.PSSEntityRefInst;

/**
 * The type {@code ref C} of a field or variable that refers to a component instance (PSS
 * 3.1 Section 7.10). The component type is named, and resolved when it is first needed,
 * as it may be declared after the reference (Section 18.2).
 */
public class PSSEntityRefModel extends PSSRefModel {

    /** the entity type as written */
    private final PSSDataTypeModel m_entity;

    /**
     * Constructs the reference type of the entity type that entity names.
     *
     * @param entity the entity type as written
     */
    public PSSEntityRefModel(PSSDataTypeModel entity) {
        super("ref " + entity.getText());
        m_entity = entity;
    }

    /** @return the entity type as written */
    public PSSDataTypeModel entityName() {
        return m_entity;
    }

    /**
     * The type that the references of this type refer to.
     *
     * @return the resolved entity type
     */
    public PSSModel entityType() {
        return m_entity.resolve();
    }

    /**
     * Two reference types are the same when they name the same entity type; component
     * inheritance is not supported, so no derived type stands for its base (PSS 3.1
     * Sections 8.3 and 8.5.3).
     */
    @Override
    public boolean isCompatible(PSSModel m) {
        return m instanceof PSSEntityRefModel && ((PSSEntityRefModel) m).entityType() == entityType();
    }

    @Override
    public String getText() {
        return getId();
    }

    @Override
    public PSSEntityRefInst declInst(String id, boolean rand) {
        return new PSSEntityRefInst(id, this);
    }
}
