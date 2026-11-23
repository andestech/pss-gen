package pssgen.inst;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import pssgen.model.PSSIntModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSSetModel;
import pssgen.util.PSSMessage;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSListVal;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSSetVal;
import pssgen.value.PSSVal;

/**
 * A {@code PSSSetInst} is an instance of a set.
 */
public class PSSSetInst extends PSSInst implements PSSIAggregate {

    /** the data type of set elements */
    PSSModel m_elem_type_model;

    /** the set elements */
    Map<PSSVal, PSSInst> m_set = new HashMap<PSSVal, PSSInst>();

    /** set by holdValuesAsGiven(): the elements hold the values they are given */
    private boolean m_as_given;

    NativeMethod m_method_size = new NativeMethod("size", 0, false) {
        protected PSSInst doEval(List<PSSVal> args) {
            return size();
        }
    };

    NativeMethod m_method_clear = new NativeMethod("clear", 0, true) {
        protected PSSInst doEval(List<PSSVal> args) {
            clear();
            return null;
        }
    };

    NativeMethod m_method_delete = new NativeMethod("delete", 1, true) {
        protected PSSInst doEval(List<PSSVal> args) {
            delete(args.get(0));
            return null;
        }
    };

    NativeMethod m_method_insert = new NativeMethod("insert", 1, true) {
        protected PSSInst doEval(List<PSSVal> args) {
            insert(args.get(0));
            return null;
        }
    };

    NativeMethod m_method_to_list = new NativeMethod("to_list", 0, false) {
        protected PSSInst doEval(List<PSSVal> args) {
            return toList();
        }
    };

    /**
     * Constructs an empty set.
     *
     * @param id         the name of this set
     * @param type_model the data type of this set
     */
    public PSSSetInst(String id, PSSSetModel type_model) {
        super(id, "set<" + type_model.getId() + ">", type_model, false);
        m_elem_type_model = type_model.getElementTypeModel();

        /* register native methods */
        addNativeMethod(m_method_size);
        addNativeMethod(m_method_clear);
        addNativeMethod(m_method_delete);
        addNativeMethod(m_method_insert);
        addNativeMethod(m_method_to_list);
    }

    /**
     * Returns an empty set with elements of a specified data type.
     *
     * @param id              the name of this set
     * @param elem_type_model the type of set elements
     * @return an empty set
     */
    public static PSSSetInst ofElementDataType(String id, PSSModel elem_type_model) {
        return new PSSSetInst(id, new PSSSetModel(elem_type_model));
    }

    @Override
    public PSSSetModel getTypeModel() {
        return (PSSSetModel) super.getTypeModel();
    }

    /**
     * Returns the type of set elements.
     *
     * @return the type of set elements
     */
    public PSSModel getElementTypeModel() {
        PSSSetModel m = getTypeModel();
        return m == null ? null : m.getElementTypeModel();
    }

    @Override
    public void assign(PSSVal val) {
        m_set.clear();

        // PSS 3.1 Section 20.3.2
        // Parameters of aggregate data types are passed as a handle.
        // Assigning a reference to an aggregate variable is possible in a function.
        val = PSSRefVal.deref(val);

        if (val instanceof PSSListVal) {
            PSSListVal s = (PSSListVal) val;
            for (PSSVal e : s.getValList())
                insert(e);
        } else if (val instanceof PSSSetVal) {
            PSSSetVal s = (PSSSetVal) val;
            for (PSSVal e : s.getSet()) {
                insert(e);
            }
        } else
            PSSMessage.Fatal("The set type should be assigned as a value_list_literal.");
    }

    @Override
    public void holdValuesAsGiven() {
        m_as_given = true;
        for (PSSInst e : m_set.values())
            e.holdValuesAsGiven();
    }

    @Override
    public PSSInst indexOf(PSSVal idx) {
        PSSMessage.Fatal("According to PSS Standard V3.1 - " +
                "section 7.9.5.1, Set has no index operator.");
        return null;
    }

    /**
     * Returns the size of this set.
     *
     * @return the size of this set
     */
    public PSSInst size() {
        // PSS 3.1 Section 7.9: the result type is int
        PSSIntInst res = new PSSIntInst("", false, PSSIntModel.DEFAULT_INT_SIZE, true);
        res.setReadOnly(true);
        res.assign(new PSSIntVal(m_set.size()));
        return res;
    }

    /**
     * Removes all set elements.
     */
    public void clear() {
        m_set.clear();
    }

    /**
     * Removes an element from this set.
     *
     * @param elem the element to be removed
     */
    public void delete(PSSVal elem) {
        if (m_set.remove(elementOf(elem)) == null)
            PSSMessage.Error("SetInst", "Deleting \"" + elem.getText() + "\" " +
                    "is illegal because it does not exist in \"" + getId() + "\".");
    }

    /**
     * The element as this set holds it. An integer element is the value it takes in the
     * element type (PSS 3.1 Section 8.7.2), the value its instance stores, so 0x1F and 15 are
     * one element of a set whose element type is bit[4].
     */
    private PSSVal elementOf(PSSVal elem) {
        if (m_as_given || !(m_elem_type_model instanceof PSSIntModel) || !(elem instanceof PSSIntVal))
            return elem;
        PSSIntModel m = (PSSIntModel) m_elem_type_model;
        return new PSSIntVal(PSSIntInst.convert(elem.toBigInteger(), m.getSize(), m.isSigned()), m);
    }

    /**
     * Inserts an element to this set.
     *
     * @param e an element to be inserted
     */
    public void insert(PSSInst e) {
        if (m_elem_type_model.isCompatible(e.getTypeModel())) {
            m_set.put(e.toVal(), e);
        } else
            PSSMessage.Error("SetInst", "The data type of the inserted " +
                    "element shall be the same as the set element.");
    }

    /**
     * Inserts an element to this set.
     *
     * @param e an element to be inserted
     */
    public void insert(PSSVal e) {
        if (m_elem_type_model.isCompatible(PSSRefVal.typeOf(e))) {
            PSSInst i = m_elem_type_model.declInst("", false);
            i.setOwner(this);
            if (m_as_given)
                i.holdValuesAsGiven();
            i.assign(e);
            m_set.put(i.toVal(), i);
        } else
            PSSMessage.Error("SetInst", "The data type of the inserted " +
                    "element shall be the same as the set element.");
    }

    /**
     * Converts this set to a list.
     *
     * @return a list containing all elements in this set.
     */
    public PSSListInst toList() {
        PSSListInst list = PSSListInst.ofElementDataType("", m_elem_type_model);
        if (m_as_given)
            list.holdValuesAsGiven();
        for (PSSInst i : m_set.values()) {
            if (i instanceof PSSIScalarInst)
                list.pushBack(i.toVal());
            else
                list.pushBack(i);
        }
        return list;
    }

    @Override
    public PSSSetVal toVal() {
        PSSSetVal collectedVal = new PSSSetVal(getTypeModel());
        for (PSSInst elem : m_set.values())
            collectedVal.insert(elem.toVal());
        return collectedVal;
    }

    @Override
    public void randomize() {
        // PSS Standard V3.1 - 7.1 Data types General
        // The set collection type is not randomizable.
    }

    @Override
    public PSSVal emptyCollectionVal() {
        return new PSSSetVal(null);
    }

    @Override
    public boolean holdsValuesAsGiven() {
        return m_as_given;
    }
}
