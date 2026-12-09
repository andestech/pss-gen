package pssgen.model;

import pssgen.inst.PSSRefInst;
import pssgen.util.PSSException;

/**
 * A {@code PSSRefModel} is the data type of a reference. A reference can point
 * to a variable of a type category, or a variable of a plain data type.
 */
public class PSSRefModel extends PSSModel {

    /** the type category of this reference */
    PSSTypeCategory m_type_category;

    /** the plain data type of this reference */
    PSSModel m_data_model;

    /**
     * The type of the value null (PSS 3.1 Section 7.10.1 c)), which refers to no entity:
     * neither a type category nor a plain data type.
     */
    public static final PSSRefModel NULL = new PSSRefModel();

    private PSSRefModel() {
        super("null");
        m_type_category = null;
        m_data_model = null;
    }

    /**
     * Constructs a reference type of neither a type category nor a plain data type, which
     * a subclass describes.
     *
     * @param id the name of the type
     */
    protected PSSRefModel(String id) {
        super(id);
        m_type_category = null;
        m_data_model = null;
    }

    /**
     * Constructs a reference type of a type category.
     *
     * @param type_category a type category
     */
    public PSSRefModel(PSSTypeCategory type_category) {
        super("ref " + type_category.toString());
        m_type_category = type_category;
        m_data_model = null;
    }

    /**
     * Constructs a reference type of a plain data type.
     *
     * @param data_model a plain data type
     */
    public PSSRefModel(PSSModel data_model) {
        super("ref " + data_model.getId());
        m_type_category = null;
        m_data_model = data_model;
    }

    /**
     * Returns {@code true} if this is a reference of a type category.
     *
     * @return {@code true} if this is a reference of a type category
     */
    public boolean isTypeCategory() {
        return m_type_category != null;
    }

    /**
     * Returns {@code true} if this is a reference of a plain data type.
     *
     * @return {@code true} if this is a reference of a plain data type
     */
    public boolean isPlainDataType() {
        return m_data_model != null;
    }

    /**
     * Returns the data type pointed to by references of this type
     *
     * @return the data type pointed to by references of this type
     */
    public PSSTypeCategory getTypeCategory() {
        return m_type_category;
    }

    /**
     * Returns the plain data type.
     *
     * @return the plain data type
     */
    public PSSModel getPlainTypeModel() {
        return m_data_model;
    }

    /**
     * False when a and b are collection types that differ in an integer type they hold:
     * the width or the signedness of an element, key or value type. A handle makes the
     * callee work on the instance of the caller (PSS 3.1 Section 20.3.2), so nothing
     * converts the elements, and PSS 3.1 has no cast of a collection (Section 7.12.1).
     * Types that are no collections of the same kind are left to isCompatible.
     *
     * @param a a type, or null
     * @param b a type, or null
     * @return whether the integer types that a and b hold are the same
     */
    public static boolean holdsSameIntegers(PSSModel a, PSSModel b) {
        a = denoted(a);
        b = denoted(b);
        if (a == null || b == null)
            return true;
        if (a.getClass() == PSSIntModel.class && b.getClass() == PSSIntModel.class)
            return a.equals(b);
        if (a instanceof PSSMapModel && b instanceof PSSMapModel)
            return holdsSameIntegers(((PSSMapModel) a).getKeyType(), ((PSSMapModel) b).getKeyType())
                    && holdsSameIntegers(((PSSMapModel) a).getValueType(), ((PSSMapModel) b).getValueType());
        PSSModel ea = elementType(a);
        PSSModel eb = elementType(b);
        return ea == null || eb == null || holdsSameIntegers(ea, eb);
    }

    /** The element type of a list, array or set type, else null. */
    private static PSSModel elementType(PSSModel t) {
        if (t instanceof PSSListModel)
            return ((PSSListModel) t).getElementTypeModel();
        if (t instanceof PSSArrayModel)
            return ((PSSArrayModel) t).getElementTypeModel();
        if (t instanceof PSSSetModel)
            return ((PSSSetModel) t).getElementTypeModel();
        return null;
    }

    /** t, or the type that a named type t denotes; null when the name does not resolve. */
    private static PSSModel denoted(PSSModel t) {
        if (!(t instanceof PSSDataTypeModel))
            return t;
        try {
            return ((PSSDataTypeModel) t).resolve();
        } catch (PSSException e) {
            return null;
        }
    }

    /**
     * The type t as a declaration writes it, for a message: 'list&lt;bit[8]&gt;',
     * 'map&lt;int,bit[8]&gt;', 'array&lt;int,4&gt;'. Any other type is named by its id.
     */
    public static String written(PSSModel t) {
        t = denoted(t) == null ? t : denoted(t);
        if (t.getClass() == PSSIntModel.class)
            return t.getText().replace(" ", "");
        if (t instanceof PSSListModel)
            return "list<" + written(((PSSListModel) t).getElementTypeModel()) + ">";
        if (t instanceof PSSSetModel)
            return "set<" + written(((PSSSetModel) t).getElementTypeModel()) + ">";
        if (t instanceof PSSMapModel)
            return "map<" + written(((PSSMapModel) t).getKeyType()) + "," + written(((PSSMapModel) t).getValueType())
                    + ">";
        if (t instanceof PSSArrayModel)
            return "array<" + written(((PSSArrayModel) t).getElementTypeModel()) + ", "
                    + ((PSSArrayModel) t).m_size_exp.getText() + ">";
        return t.getId();
    }

    @Override
    public boolean isCompatible(PSSModel m) {
        // A component reference of type ref C is a reference of the type category of C.
        if (m instanceof PSSEntityRefModel)
            return isTypeCategory() && getTypeCategory().isModelCompatible(((PSSEntityRefModel) m).entityType());
        if (m instanceof PSSRefModel) {
            PSSRefModel r = (PSSRefModel) m;
            boolean b1 = isTypeCategory();
            boolean b2 = r.isTypeCategory();
            if (b1 && b2)
                return getTypeCategory().equals(r.getTypeCategory());
            else if (b1 || b2) {
                PSSTypeCategory t = b1 ? getTypeCategory() : r.getTypeCategory();
                PSSModel o = b1 ? r.getPlainTypeModel() : getPlainTypeModel();
                return t.isModelCompatible(o);
            } else
                return getPlainTypeModel().isCompatible(r.getPlainTypeModel());
        }
        return false;
    }

    @Override
    public PSSRefInst declInst(String id, boolean rand) {
        return new PSSRefInst(id, this);
    }

}