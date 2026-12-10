package pssgen.activity;

import java.util.Map;

import pssgen.expr.PSSExpected;
import pssgen.expr.PSSExpression;
import pssgen.expr.PSSTyped;
import pssgen.inst.PSSInst;
import pssgen.inst.PSSNamespaceInst;
import pssgen.inst.PSSScope;
import pssgen.model.PSSModel;
import pssgen.util.PSSMessage;
import pssgen.value.PSSICollection;
import pssgen.value.PSSIIterator;
import pssgen.value.PSSVal;

public class PSSForeachActivity extends PSSActivity {

    String m_iterator_identifier = null;

    /**
     * An expression that should be of a collection type (array, list, map, or set)
     */
    PSSExpression m_expression = null;

    String m_index_identifier = null;

    PSSActivity m_activity_stmt = null;

    public PSSForeachActivity(String iterator, PSSExpression exp, String index, PSSActivity stmt) {
        super();
        m_iterator_identifier = iterator;
        m_expression = exp;
        m_index_identifier = index;
        m_activity_stmt = stmt;
        m_activity_stmt.setParent(this);
    }

    /**
     * Iterates the collection (see PSSTyped.iterated). The iterator and the index are
     * declared with the integer type of the elements and of the index of the collection
     * (PSS 3.1 Section 20.7.8; see PSSTyped.iteratorType and PSSTyped.indexType), so a
     * store converts to it; without one, with the type of the value, holding it as given.
     */
    @Override
    public void evalActivity(PSSInst inst) {
        flushBefore(inst, m_expression);
        PSSVal e = PSSTyped.iterated(m_expression, inst);
        PSSModel key_type = m_index_identifier == null ? null
                : PSSTyped.indexType(m_expression, inst);
        PSSModel val_type = m_iterator_identifier == null ? null
                : PSSTyped.iteratorType(m_expression, inst);
        // PSS 3.1 Section 8.4.3: an iterator or index that holds an enum value as given
        // gives its enum type to another operand.
        PSSModel coll_type = m_iterator_identifier == null && m_index_identifier == null ? null
                : PSSExpected.collectionType(m_expression, inst);

        if (!(e instanceof PSSICollection))
            PSSMessage.Error("", m_expression.getText() + " is not a collection type");

        PSSICollection c = (PSSICollection) e;
        PSSIIterator it = c.iterator();
        while (it.hasNext()) {
            Map.Entry<PSSVal, PSSVal> entry = it.next();
            PSSVal key = entry.getKey();
            PSSVal val = entry.getValue();

            /* Create a new namespace to shadow the key and value variables */
            PSSNamespaceInst foreach_inst = new PSSNamespaceInst("");
            if (m_iterator_identifier != null)
                foreach_inst.setEnumVariable(m_iterator_identifier, PSSExpected.iteratorEnum(coll_type));
            if (m_index_identifier != null)
                foreach_inst.setEnumVariable(m_index_identifier, PSSExpected.indexEnum(coll_type));
            inst.addInst(foreach_inst);

            if (m_index_identifier != null) {
                if (!c.isIndexable())
                    PSSMessage.Error("", e.getText() + " is not indexable.");
                if (key == null)
                    PSSMessage.Error("", "Expression " + m_expression.getText() + " does not have index variables");

                PSSModel key_model = key_type != null ? key_type : key.getTypeModel();
                key_model.declInst(foreach_inst, m_index_identifier, false);
                PSSInst key_inst = foreach_inst.findInstance(m_index_identifier, PSSScope.Context.ITERATOR);
                key_inst.setReadOnly(true);
                if (key_type == null)
                    key_inst.holdValuesAsGiven();
                key_inst.assign(key);
            }
            if (m_iterator_identifier != null) {
                PSSModel val_model = val_type != null ? val_type : val.getTypeModel();
                val_model.declInst(foreach_inst, m_iterator_identifier, false);
                PSSInst val_inst = foreach_inst.findInstance(m_iterator_identifier, PSSScope.Context.ITERATOR);
                val_inst.setReadOnly(true);
                if (val_type == null)
                    val_inst.holdValuesAsGiven();
                val_inst.assign(val);
            }
            m_activity_stmt.evalActivity(foreach_inst);
        }
    }

    @Override
    public void dump(String indent) {
        System.out.print(indent + "foreach (");
        if (m_iterator_identifier != null && !m_iterator_identifier.equals(""))
            System.out.print(m_iterator_identifier + " : ");
        System.out.print(m_expression.getText());
        if (m_index_identifier != null && !m_index_identifier.equals(""))
            System.out.print("[" + m_index_identifier + "]");
        m_activity_stmt.dump("  " + indent);
    }

}
