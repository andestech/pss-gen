package pssgen.inst;

import java.util.List;
import java.util.Map;

import pssgen.model.PSSArrayModel;
import pssgen.model.PSSBoolModel;
import pssgen.model.PSSDataTypeModel;
import pssgen.model.PSSEnumModel;
import pssgen.model.PSSIntModel;
import pssgen.model.PSSLexicalScope;
import pssgen.model.PSSListModel;
import pssgen.model.PSSMapModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSRefModel;
import pssgen.model.PSSSetModel;
import pssgen.model.PSSStringModel;
import pssgen.model.PSSTypeCategory;
import pssgen.util.PSSMessage;
import pssgen.value.PSSListVal;
import pssgen.value.PSSMapVal;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSVal;

/**
 * A @{code PSSRefInst} is a reference to a target instance.
 */
public class PSSRefInst extends PSSInst {

    /** the reference value */
    PSSRefVal m_ref;

    /**
     * Constructs this reference.
     *
     * @param id        the name of this reference
     * @param type_decl the model of this reference
     */
    public PSSRefInst(String id, PSSRefModel type_decl) {
        super(id, type_decl.getId(), type_decl, false);
        m_ref = null;
    }

    @Override
    public PSSRefModel getTypeModel() {
        return (PSSRefModel) super.getTypeModel();
    }

    /**
     * Constructs this reference.
     *
     * @param id   the name of this reference
     * @param type the type of this reference
     */
    public PSSRefInst(String id, String type) {
        super(id, type, false);
    }

    /**
     * Makes this reference refer to a specified instance.
     *
     * @param inst an instance
     */
    public void setReference(PSSInst inst) {
        m_ref = new PSSRefVal(getTypeModel(), inst);
    }

    /**
     * Returns the instance referred to by this reference.
     *
     * @return the instance referred to by this reference
     */
    public PSSInst getReference() {
        return m_ref.getInst();
    }

    /** The instance referred to, or null when this reference refers to none yet. */
    public PSSInst referenceOrNull() {
        return m_ref == null ? null : m_ref.getInst();
    }

    @Override
    public Boolean methodMutates(String name) {
        PSSInst r = referenceOrNull();
        return r == null ? null : r.methodMutates(name);
    }

    @Override
    public PSSInst addInst(PSSInst inst) {
        return getReference().addInst(inst);
    }

    @Override
    public void removeInst(PSSInst inst) {
        getReference().removeInst(inst);
    }

    @Override
    public boolean isComponent() {
        return getReference().isComponent();
    }

    @Override
    protected PSSInst findChild(String id) {
        return getReference().findChild(id);
    }

    @Override
    public PSSInst findInstanceUnder(String hierarchy_id) {
        return getReference().findInstanceUnder(hierarchy_id);
    }

    @Override
    public PSSInst findInstance(String hierarchy_id, PSSScope.Context context, PSSLexicalScope lex) {
        return getReference().findInstance(hierarchy_id, context, lex);
    }

    @Override
    public String hiddenByTraversal(String id, PSSScope.Context context) {
        return getReference().hiddenByTraversal(id, context);
    }

    @Override
    public PSSInst indexOf(PSSVal index) {
        return getReference().indexOf(index);
    }

    @Override
    public PSSInst evalMethod(String name, List<PSSVal> args) throws NoSuchMethodException {
        return getReference().evalMethod(name, args);
    }

    @Override
    public PSSRefVal toVal() {
        return m_ref;
    }

    @Override
    public void assign(PSSVal val) {
        if (val instanceof PSSRefVal) {
            // Pass the input reference
            PSSRefVal r = (PSSRefVal) val;
            PSSRefModel m = getTypeModel();
            // PSS 3.1 Section 20.3.2: a parameter of a reference type may be null
            if (PSSRefVal.isNull(r) && m.isTypeCategory() && m.getTypeCategory() != PSSTypeCategory.STRUCT) {
                m_ref = new PSSRefVal(m, null);
                return;
            }
            if (!m.isCompatible(r.getTypeModel()))
                incompatible(m, r);
            m_ref = r;
        } else {
            // Create a new reference. A reference of a declared collection type of scalars
            // in which no array type has a named size (typedTemporary), such as the
            // parameter or the return value of a function, holds a temporary of that type,
            // which converts the elements as an assignment does, holds the elements of a
            // set once, and stops on an array value of another size (PSS 3.1 Sections
            // 4.8.2, 4.8.3, 7.9.5, 8.3 and 8.4.3). A named size, as in array<int, N>, is
            // not evaluated, so a type with one gets no temporary of its own. Then, and
            // when the value does not fit the declared type (see fits), the temporary takes
            // the type of the value and holds the value as given. The empty literal {}
            // carries no type: it is an empty collection of the declared type (PSS 3.1
            // Section 4.8.1).
            PSSModel declared = getTypeModel().getPlainTypeModel();
            PSSModel given = val.getTypeModel();
            boolean typed = typedTemporary(declared) && (given == null || fits(declared, val));
            if (given == null && declared instanceof PSSArrayModel)
                emptyArrayError((PSSArrayModel) declared, val);
            if (typed && holdsArray(declared))
                checkSizes(declared, val, null, val);
            PSSModel m = typed || given == null ? declared : given;
            PSSInst inst = m.declInst("", false);
            inst.setOwner(this);
            if (!typed)
                inst.holdValuesAsGiven();
            inst.assign(val);
            m_ref = new PSSRefVal(new PSSRefModel(m), inst);
        }
    }

    /**
     * Returns {@code true} when a value given to a reference of type m is held in a
     * temporary of type m: m is a collection type of scalars (see holdsScalars), and no
     * array type in it has a named size. A named size is not evaluated (see
     * PSSArrayModel.hasNamedSize): an instance of such a type cannot be made, nor a value
     * checked against its size, so the value is held as given instead.
     *
     * @param m the declared type of a reference
     * @return {@code true} when the temporary has type m
     */
    static boolean typedTemporary(PSSModel m) {
        return m instanceof PSSIAggregate && holdsScalars(m, Place.FREE) && !hasNamedSize(m);
    }

    /**
     * Where a set type is in a declared type: the whole type or an element of lists from
     * it (FREE), the value type of a map in such a place (MAP_VALUE), or anywhere else
     * (NESTED). A set instance takes a value list literal as a set in the first two
     * places only, so a type with a set elsewhere holds the value as given.
     */
    private enum Place { FREE, MAP_VALUE, NESTED }

    /**
     * Returns {@code true} for a list, array, set or map type whose elements, keys and
     * values are integers, enumeration items, Booleans, strings or collections of them,
     * the types whose temporary converts the value, with a set type only of such scalars
     * and only in a FREE or MAP_VALUE place.
     *
     * @param m     a type
     * @param place where m is in the declared type
     */
    private static boolean holdsScalars(PSSModel m, Place place) {
        if (isScalar(m))
            return true;
        if (m instanceof PSSSetModel)
            return place != Place.NESTED && isScalar(((PSSSetModel) m).getElementTypeModel());
        if (m instanceof PSSListModel)
            return holdsScalars(((PSSListModel) m).getElementTypeModel(),
                    place == Place.FREE ? Place.FREE : Place.NESTED);
        if (m instanceof PSSArrayModel)
            return holdsScalars(((PSSArrayModel) m).getElementTypeModel(), Place.NESTED);
        if (m instanceof PSSMapModel)
            return holdsScalars(((PSSMapModel) m).getKeyType(), Place.NESTED)
                    && holdsScalars(((PSSMapModel) m).getValueType(),
                            place == Place.FREE ? Place.MAP_VALUE : Place.NESTED);
        return false;
    }

    /**
     * Returns {@code true} for an integer, enumeration, Boolean or string type. An
     * enumeration type is given by its name (PSSDataTypeModel); a type PSSGen does not
     * support, a subclass of that class, is not resolved, so a value held as given does
     * not report it.
     */
    private static boolean isScalar(PSSModel m) {
        if (m instanceof PSSIntModel || m instanceof PSSEnumModel || m instanceof PSSBoolModel
                || m instanceof PSSStringModel)
            return true;
        return m.getClass() == PSSDataTypeModel.class && ((PSSDataTypeModel) m).resolve() instanceof PSSEnumModel;
    }

    /** The element type of a list, array or set type m; null for any other type. */
    private static PSSModel elementType(PSSModel m) {
        if (m instanceof PSSListModel)
            return ((PSSListModel) m).getElementTypeModel();
        if (m instanceof PSSArrayModel)
            return ((PSSArrayModel) m).getElementTypeModel();
        if (m instanceof PSSSetModel)
            return ((PSSSetModel) m).getElementTypeModel();
        return null;
    }

    /**
     * Returns {@code true} when a temporary of type m takes val: a value list literal
     * whose elements each fit the element type of a list, array or set type m, as a
     * literal has the collection type of its context (PSS 3.1 Section 4.8.2); the empty
     * literal {} for a map type m (Section 4.8.1); a map value whose keys and values each
     * fit the key and value types of a map type m; any other value whose type m accepts.
     */
    private static boolean fits(PSSModel m, PSSVal val) {
        if (val instanceof PSSListVal && ((PSSListVal) val).isLiteral()) {
            if (m instanceof PSSMapModel && ((PSSListVal) val).getValList().isEmpty())
                return true;
            PSSModel elem = elementType(m);
            if (elem == null)
                return false;
            for (PSSVal e : ((PSSListVal) val).getValList())
                if (!fits(elem, e))
                    return false;
            return true;
        }
        if (val instanceof PSSMapVal && m instanceof PSSMapModel) {
            PSSModel kt = ((PSSMapModel) m).getKeyType();
            PSSModel vt = ((PSSMapModel) m).getValueType();
            for (Map.Entry<PSSVal, PSSVal> e : ((PSSMapVal) val).entriesInOrder())
                if (!fits(kt, e.getKey()) || !fits(vt, e.getValue()))
                    return false;
            return true;
        }
        PSSModel given = PSSRefVal.typeOf(val);
        return given == null || m.isCompatible(given);
    }

    /** Returns {@code true} when m is, or has as an element, key or value type, an array type of a named size. */
    private static boolean hasNamedSize(PSSModel m) {
        if (m instanceof PSSArrayModel)
            return ((PSSArrayModel) m).hasNamedSize() || hasNamedSize(((PSSArrayModel) m).getElementTypeModel());
        if (m instanceof PSSListModel)
            return hasNamedSize(((PSSListModel) m).getElementTypeModel());
        if (m instanceof PSSMapModel)
            return hasNamedSize(((PSSMapModel) m).getKeyType()) || hasNamedSize(((PSSMapModel) m).getValueType());
        return false;
    }

    /** Returns {@code true} when m is, or has as an element, key or value type, an array type, whose size a value is checked against. */
    static boolean holdsArray(PSSModel m) {
        if (m instanceof PSSArrayModel)
            return true;
        if (m instanceof PSSListModel)
            return holdsArray(((PSSListModel) m).getElementTypeModel());
        if (m instanceof PSSMapModel)
            return holdsArray(((PSSMapModel) m).getKeyType()) || holdsArray(((PSSMapModel) m).getValueType());
        return false;
    }

    /**
     * Where a part is in the whole value given, for a message: element index of the
     * value at outer, a key of it, or the value of key key of it. Its text is made only
     * for a message.
     */
    private static final class Part {
        final Part outer;
        final int index;
        final PSSVal key;
        final boolean is_key;

        Part(Part outer, int index, PSSVal key, boolean is_key) {
            this.outer = outer;
            this.index = index;
            this.key = key;
            this.is_key = is_key;
        }

        String text() {
            String s = is_key ? "a key" : key != null ? "the value of key " + key.getText() : "element " + index;
            return outer == null ? s : s + " of " + outer.text();
        }
    }

    /**
     * Stops when the value given to a parameter or returned as a value of a collection
     * type, or an element, key or value in it, is the value of a list or an array with
     * another number of elements than the array type it is given to: a value list literal
     * has the number of elements of its array type (PSS 3.1 Section 4.8.2), and an array
     * is assigned only from an array of the same size (Section 8.3). The parts of the value
     * are visited only where their type holds an array type.
     *
     * @param type the type the value is given to
     * @param val  the value
     * @param part where the value is in the whole value, or null for the whole value
     * @param all  the whole value
     */
    private void checkSizes(PSSModel type, PSSVal val, Part part, PSSVal all) {
        PSSVal v = PSSRefVal.deref(val);
        if (v instanceof PSSListVal) {
            PSSListVal l = (PSSListVal) v;
            PSSModel elem;
            if (type instanceof PSSArrayModel) {
                PSSArrayModel a = (PSSArrayModel) type;
                if (l.size() != a.getArraySize())
                    sizeError(a, l, part, all);
                elem = a.getElementTypeModel();
            } else if (type instanceof PSSListModel) {
                elem = ((PSSListModel) type).getElementTypeModel();
            } else {
                return;
            }
            if (!holdsArray(elem))
                return;
            List<PSSVal> elems = l.getValList();
            for (int i = 0; i < elems.size(); i++)
                checkSizes(elem, elems.get(i), new Part(part, i, null, false), all);
        } else if (v instanceof PSSMapVal && type instanceof PSSMapModel) {
            PSSModel kt = ((PSSMapModel) type).getKeyType();
            PSSModel vt = ((PSSMapModel) type).getValueType();
            boolean keys = holdsArray(kt);
            boolean values = holdsArray(vt);
            if (!keys && !values)
                return;
            for (Map.Entry<PSSVal, PSSVal> e : ((PSSMapVal) v).entriesInOrder()) {
                if (keys)
                    checkSizes(kt, e.getKey(), new Part(part, 0, e.getKey(), true), all);
                if (values)
                    checkSizes(vt, e.getValue(), new Part(part, 0, e.getKey(), false), all);
            }
        }
    }

    private void sizeError(PSSArrayModel type, PSSListVal v, Part part, PSSVal all) {
        String value = (v.isLiteral() ? "The value " : v.isArray() ? "The array value " : "The list value ")
                + v.getText();
        if (part != null)
            value += " (" + part.text() + " of " + PSSRefVal.deref(all).getText() + ")";
        PSSMessage.Error(v.isLiteral() ? "PSS 3.1 Section 4.8.2" : "PSS 3.1 Section 8.3",
                given(value) + " has " + v.size() + " elements; a value of type " + type.getText() + " has "
                        + type.getArraySize());
    }

    /**
     * Stops on the empty literal {} given to a parameter or returned as a value of an
     * array type: the literal is an empty collection of a list, set or map type (PSS 3.1
     * Section 4.8.1), and an array has the elements of its size. The size is not named
     * where it is not evaluated (see PSSArrayModel.hasNamedSize).
     */
    private void emptyArrayError(PSSArrayModel type, PSSVal val) {
        PSSMessage.Error("PSS 3.1 Section 4.8.1", given("The value " + PSSRefVal.deref(val).getText())
                + " is an empty collection; a value of type " + type.getText() + " has "
                + (type.hasNamedSize() ? "the elements of its size" : type.getArraySize() + " elements"));
    }

    /**
     * Stops on the reference r, which a reference of type m does not take. An aggregate
     * given to a parameter is passed as a handle to the instance of the caller (PSS 3.1
     * Section 20.3.2), so it has the type of the parameter; an array of another size is
     * not an array of that size, as in an assignment (PSS 3.1 Section 8.3).
     */
    private void incompatible(PSSRefModel m, PSSRefVal r) {
        PSSModel want = m.getPlainTypeModel();
        PSSModel got = r.getTypeModel().getPlainTypeModel();
        String want_text = want == null ? m.getId() : PSSRefModel.written(want);
        String got_text = got == null ? r.getTypeModel().getId() : PSSRefModel.written(got);
        boolean sizes = want instanceof PSSArrayModel && got instanceof PSSArrayModel
                && !((PSSArrayModel) want).hasNamedSize() && !((PSSArrayModel) got).hasNamedSize()
                && ((PSSArrayModel) want).getArraySize() != ((PSSArrayModel) got).getArraySize();
        PSSInst f = getContainer();
        String arg = f instanceof PSSFunctionInst ? ((PSSFunctionInst) f).argumentText(this) : null;
        String value = arg != null ? "The argument '" + arg + "'" : "The value " + r.getText();
        String head = f instanceof PSSFunctionInst ? given(value + " of type " + got_text)
                : value + " of type " + got_text + " assigned to '" + getId() + "'";
        boolean parameter = f instanceof PSSFunctionInst && !getId().endsWith(":return>");
        PSSMessage.Error(parameter && !sizes ? "PSS 3.1 Section 20.3.2" : "PSS 3.1 Section 8.3",
                head + " does not have the type " + want_text);
    }

    /** The head of a message on value, given to this parameter or returned by its function. */
    private String given(String value) {
        PSSInst f = getContainer();
        String where = f instanceof PSSFunctionInst ? ((PSSFunctionInst) f).where() : "";
        String what = getId().endsWith(":return>") ? "returned by" : "given to parameter '" + getId() + "' of";
        return where + value + " " + what + " '" + (f instanceof PSSFunctionInst ? ((PSSFunctionInst) f).callText() : f == null ? "" : f.toString()) + "'";
    }
}