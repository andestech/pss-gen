package pssgen.model;

/**
 * A {@code PSSAnnotationModel} is an annotation type (PSS 3.1 Section 7.13). PSSGen
 * recognizes no annotation type and disregards every annotation, so the model holds
 * the name only: it lets name resolution tell an annotation type from a data type.
 */
public class PSSAnnotationModel extends PSSModel {

	/**
	 * Constructs this annotation type.
	 *
	 * @param id the name of the annotation type
	 */
	public PSSAnnotationModel(String id) {
		super(id);
	}

	/**
	 * The text of the PSS-ERROR of a data type that names an annotation type, which is
	 * not a data type (PSS 3.1 Section 7.13).
	 *
	 * @param type the name of the type as written
	 * @return the text after the location
	 */
	public static String notADataType(String type) {
		return "annotation type '" + type + "' is not a data type";
	}
}
