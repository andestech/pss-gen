package pssgen.inst;

import java.util.*;

import pssgen.model.PSSIntModel;
import pssgen.model.PSSListModel;
import pssgen.model.PSSModel;
import pssgen.model.PSSRefModel;
import pssgen.util.PSSMessage;
import pssgen.value.PSSIntVal;
import pssgen.value.PSSListVal;
import pssgen.value.PSSRefVal;
import pssgen.value.PSSVal;

/**
 * A {@code PSSListInst} is an instance holding a list of elements.
 */
public class PSSListInst extends PSSInst implements PSSIAggregate {

    /** the data type of the list elements */
    PSSModel m_elem_type_model;

    /** the list elements */
    List<PSSInst> m_list = new ArrayList<PSSInst>();

    /** set by holdValuesAsGiven(): the elements hold the values they are given */
    private boolean m_as_given;

    /**
     * true while a solve randomizes the elements of this list (see
     * {@link #markRandomized(boolean)}); run-time state of the solve
     */
    private transient boolean m_randomized;

    /**
     * the index of the first element whose name may be out of date, or
     * {@code Integer.MAX_VALUE} when every name is current (see {@link #nameElements()})
     */
    private transient int m_names_from = Integer.MAX_VALUE;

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
            return delete(args.get(0));
        }
    };

    NativeMethod m_method_insert = new NativeMethod("insert", 2, true) {
        protected PSSInst doEval(List<PSSVal> args) {
            insert(args.get(0), args.get(1));
            return null;
        }
    };

    NativeMethod m_method_pop_front = new NativeMethod("pop_front", 0, true) {
        protected PSSInst doEval(List<PSSVal> args) {
            return popFront();
        }
    };

    NativeMethod m_method_push_front = new NativeMethod("push_front", 1, true) {
        protected PSSInst doEval(List<PSSVal> args) {
            pushFront(args.get(0));
            return null;
        }
    };

    NativeMethod m_method_pop_back = new NativeMethod("pop_back", 0, true) {
        protected PSSInst doEval(List<PSSVal> args) {
            return popBack();
        }
    };

    NativeMethod m_method_push_back = new NativeMethod("push_back", 1, true) {
        protected PSSInst doEval(List<PSSVal> args) {
            pushBack(args.get(0));
            return null;
        }
    };

    NativeMethod m_method_to_set = new NativeMethod("to_set", 0, false) {
        protected PSSInst doEval(List<PSSVal> args) {
            return toSet();
        }
    };

    NativeMethod m_method_shuffle = new NativeMethod("shuffle", 0, true) {
        protected PSSInst doEval(List<PSSVal> args) {
            shuffle();
            return null;
        }
    };

    /**
     * Constructs this list, which is not random.
     *
     * @param id         the name of this list
     * @param type_model the data type of this list elements
     */
    public PSSListInst(String id, PSSListModel type_model) {
        this(id, type_model, false);
    }

    /**
     * Constructs this list.
     *
     * @param id         the name of this list
     * @param type_model the data type of this list elements
     * @param rand       {@code true} for a rand list, whose elements are randomized with
     *                   its context (PSS 3.1 Section 7.9.3.4)
     */
    public PSSListInst(String id, PSSListModel type_model, boolean rand) {
        super(id, "list<" + type_model.getId() + ">", type_model, rand);
        m_elem_type_model = type_model.getElementTypeModel();

        addNativeMethod(m_method_size);
        addNativeMethod(m_method_clear);
        addNativeMethod(m_method_delete);
        addNativeMethod(m_method_insert);
        addNativeMethod(m_method_pop_front);
        addNativeMethod(m_method_push_front);
        addNativeMethod(m_method_pop_back);
        addNativeMethod(m_method_push_back);
        addNativeMethod(m_method_to_set);
        addNativeMethod(m_method_shuffle);
    }

    /**
     * Returns an empty list with elements of a specified type.
     *
     * @param id the name of this list
     * @param m  the data type of list elements
     * @return an empty list
     */
    public static PSSListInst ofElementDataType(String id, PSSModel m) {
        return new PSSListInst(id, new PSSListModel(m));
    }

    @Override
    public PSSListModel getTypeModel() {
        return (PSSListModel) super.getTypeModel();
    }

    /**
     * Returns the type of list elements.
     *
     * @return the type of list elements
     */
    public PSSModel getElementTypeModel() {
        return getTypeModel().getElementTypeModel();
    }

    /**
     * Creates the element that holds a value at an index. The elements of a rand list are
     * rand, as those of a rand array are, and each element is named after the list and its
     * index, as an array element is, so that messages and the solver's domain lines name it.
     */
    private PSSInst getNewElementInst(PSSVal element, int index) {
        PSSInst elemInst = m_elem_type_model.declInst(getId() + "[" + index + "]", isRand());
        elemInst.setOwner(this);
        if (m_as_given)
            elemInst.holdValuesAsGiven();
        elemInst.assign(element);
        return elemInst;
    }

    @Override
    public void holdValuesAsGiven() {
        m_as_given = true;
        for (PSSInst e : m_list)
            e.holdValuesAsGiven();
    }

    /**
     * Records that the elements from an index on moved, so that their names are out of
     * date. They are renamed when a name is next read, which keeps a change at the front
     * of a long list as cheap as the shift of the elements it makes.
     */
    private void renumber(int from) {
        if (from < m_names_from)
            m_names_from = from;
    }

    /**
     * Renames the elements that moved after their index. Only the elements this list owns
     * are renamed: the elements of an array, set or map that a conversion such as
     * {@code to_list()} puts into a list keep their own names.
     */
    @Override
    void nameElements() {
        int from = m_names_from;
        if (from == Integer.MAX_VALUE)
            return;
        m_names_from = Integer.MAX_VALUE;
        String id = getId();
        for (int i = from; i < m_list.size(); i++) {
            PSSInst e = m_list.get(i);
            if (e.getContainer() == this)
                e.rename(id + "[" + i + "]");
        }
    }

    @Override
    void rename(String id) {
        super.rename(id);
        renumber(0);
    }

    /**
     * Marks this list as randomized by the current solve, or releases it when the solve
     * ends. The solver marks a rand list when it registers its elements, after pre_solve.
     *
     * @param randomized {@code true} while the solve randomizes this list
     */
    public void markRandomized(boolean randomized) {
        m_randomized = randomized;
    }

    /**
     * Tells whether a solve is randomizing the elements of this list.
     *
     * @return {@code true} from the registration of the elements to the end of the solve
     */
    public boolean isRandomized() {
        return m_randomized;
    }

    /**
     * PSS 3.1 Section 7.9.3.4: random-size lists are not supported, and the size of a list
     * is an invariant while the list is randomized. The solver registered the elements the
     * list had when the solve started and draws their values, so no change may add, remove,
     * replace or reorder one until the solve ends, also not through a function called from
     * a constraint, which gets the list by handle (Section 20.3.2).
     *
     * @param operation the method name, or "=" for an assignment
     */
    private void checkNotRandomized(String operation) {
        if (m_randomized)
            PSSMessage.Error("PSS 3.1 Section 7.9.3.4", "Rand list '" + getHierarchyId()
                    + "' shall not be modified while it is randomized: '" + operation + "'");
    }

    /**
     * Returns the elements of this list.
     *
     * @return the elements of this list, in index order
     */
    public List<PSSInst> elements() {
        return Collections.unmodifiableList(m_list);
    }

    private int getIndexInteger(PSSVal index) {
        if (!(index instanceof PSSIntVal))
            PSSMessage.Error("ListInst", "An index should be an integer value.");
        return index.toInt();
    }

    @Override
    public void assign(PSSVal val) {
        // PSS 3.1 Section 20.3.2
        // Parameters of aggregate data types are passed as a handle.
        // Assigning a reference to an aggregate variable is possible in a function.
        val = PSSRefVal.deref(val);

        // PSS 3.1 Section 7.9.3.1: the assignment to a list copies a list-type expression.
        if (!(val instanceof PSSListVal))
            PSSMessage.Error("PSS 3.1 Section 7.9.3.1", "The value " + val.getText()
                    + (val.getTypeModel() == null ? "" : " of type " + PSSRefModel.written(val.getTypeModel()))
                    + " assigned to the list '" + getId() + "' is not a list");

        PSSListVal listval = (PSSListVal) val;

        checkNotRandomized("=");
        m_list.clear();
        for (PSSVal elem : listval.getValList())
            m_list.add(getNewElementInst(elem, m_list.size()));
    }

    @Override
    public PSSListVal toVal() {
        PSSListVal collectedVal = new PSSListVal(getTypeModel());
        for (PSSInst elem : m_list)
            collectedVal.add(elem.toVal());
        return collectedVal;
    }

    /**
     * Draws the elements of a rand list in index order, as an array draws its elements
     * (PSS 3.1 Sections 7.9.3.4, 13.4.2); the size stays as it is.
     */
    @Override
    public void randomize() {
        if (isRand()) {
            for (PSSInst elem : m_list)
                elem.randomize();
        }
    }

    @Override
    public PSSInst indexOf(PSSVal index) {
        int idx = getIndexInteger(index);
        PSSInst res = null;
        try {
            res = m_list.get(idx);
        } catch (IndexOutOfBoundsException e) {
            PSSMessage.Error("ListInst", "'" + getHierarchyId() + "'" +
                    "index '" + idx + "' is out of range.");
        }
        return res;
    }

    /**
     * Returns the size of this list.
     *
     * @return the size of this list
     */
    public PSSIntInst size() {
        // PSS 3.1 Section 7.9: the result type is int
        PSSIntInst res = new PSSIntInst("", false, PSSIntModel.DEFAULT_INT_SIZE, true);
        res.setReadOnly(true);
        res.assign(new PSSIntVal(m_list.size()));
        return res;
    }

    /**
     * Removes all elements from this list.
     */
    public void clear() {
        checkNotRandomized("clear");
        m_list.clear();
    }

    /**
     * Removes an element at a specified index from this list.
     *
     * @param index an index
     * @return the removed element
     */
    public PSSInst delete(int index) {
        checkNotRandomized("delete");
        PSSInst res = null;
        try {
            res = m_list.remove(index);
        } catch (IndexOutOfBoundsException e) {
            PSSMessage.Error("ListInst", "'" + getHierarchyId() + "'" +
                    "index '" + index + "' is out of range.");
        }
        renumber(index);
        return res;
    }

    /**
     * Removes an element at a specified index from this list.
     *
     * @param index an index
     * @return the removed element
     */
    public PSSInst delete(PSSVal index) {
        return delete(getIndexInteger(index));
    }

    /**
     * Inserts an element at a specified index.
     *
     * @param index   an index
     * @param element an element to be inserted
     */
    public void insert(int index, PSSInst element) {
        if (!m_elem_type_model.isCompatible(element.getTypeModel()))
            PSSMessage.Error("ListInst", "The element type " +
                    element.getTypeModel().getText() + " of " +
                    element.toVal().getText() + " is incompatible with list " + getId());

        checkNotRandomized("insert");
        try {
            m_list.add(index, element);
        } catch (IndexOutOfBoundsException e) {
            PSSMessage.Error("ListInst", "Set.Insert() is illegal because " +
                    "the index " + index + " is greater than the " +
                    "size of " + getId());
        }
        renumber(index + 1);
    }

    /**
     * Inserts an element at a specified index.
     *
     * @param index   an index
     * @param element an element to be inserted
     */
    public void insert(int index, PSSVal element) {
        if (!m_elem_type_model.isCompatible(PSSRefVal.typeOf(element)))
            PSSMessage.Error("ListInst", "The element type " +
                    PSSRefVal.typeOf(element).getText() + " of " +
                    element.getText() + " is incompatible with list " + getId());

        checkNotRandomized("insert");
        if (index < 0 || index > m_list.size())
            PSSMessage.Error("ListInst", "List.insert() is illegal because " +
                    "the index " + index + " is greater than the " +
                    "size of " + getId());
        m_list.add(index, getNewElementInst(element, index));
        renumber(index + 1);
    }

    /**
     * Inserts an element at a specified index.
     *
     * @param index   an index
     * @param element an element to be inserted
     */
    public void insert(PSSVal index, PSSInst element) {
        insert(getIndexInteger(index), element);
    }

    /**
     * Inserts an element at a specified index.
     *
     * @param index   an index
     * @param element an element to be inserted
     */
    public void insert(PSSVal index, PSSVal element) {
        insert(getIndexInteger(index), element);
    }

    /**
     * Removes the first element from this list.
     *
     * @return the first element
     */
    public PSSInst popFront() {
        checkNotRandomized("pop_front");
        PSSInst res = m_list.remove(0);
        renumber(0);
        return res;
    }

    /**
     * Inserts an element to the front of this list.
     *
     * @param element an element to be inserted
     */
    public void pushFront(PSSInst element) {
        checkNotRandomized("push_front");
        insert(0, element);
    }

    /**
     * Inserts an element to the front of this list.
     *
     * @param element an element to be inserted
     */
    public void pushFront(PSSVal element) {
        checkNotRandomized("push_front");
        insert(0, element);
    }

    /**
     * Removes the last element from this list.
     *
     * @return the last element, or {@code null} if this list is empty
     */
    public PSSInst popBack() {
        checkNotRandomized("pop_back");
        if (m_list.isEmpty())
            return null;

        return m_list.remove(m_list.size() - 1);
    }

    /**
     * Inserts an element to the back of this list.
     *
     * @param element an element to be inserted
     */
    public void pushBack(PSSInst element) {
        checkNotRandomized("push_back");
        insert(m_list.size(), element);
    }

    /**
     * Inserts an element to the back of this list.
     *
     * @param element an element to be inserted
     */
    public void pushBack(PSSVal element) {
        checkNotRandomized("push_back");
        insert(m_list.size(), element);
    }

    /**
     * Converts this list to a set.
     *
     * @return the set view of this list
     */
    public PSSSetInst toSet() {
        PSSSetInst collectedVal = PSSSetInst.ofElementDataType("", m_elem_type_model);
        if (m_as_given)
            collectedVal.holdValuesAsGiven();
        for (PSSInst elem : m_list) {
            if (elem instanceof PSSIScalarInst)
                collectedVal.insert(elem.toVal());
            else
                collectedVal.insert(elem);
        }
        return collectedVal;
    }

    /**
     * Reorders all elements in the list.
     * 
     * @note Support after PSSv2.1
     */
    public void shuffle() {
        checkNotRandomized("shuffle");
        Random rnd = run().random("shuffle()").getRandomObj();
        Collections.shuffle(m_list, rnd);
        renumber(0);
    }

    @Override
    public PSSVal emptyCollectionVal() {
        return new PSSListVal(null);
    }

    @Override
    public boolean holdsValuesAsGiven() {
        return m_as_given;
    }
};
