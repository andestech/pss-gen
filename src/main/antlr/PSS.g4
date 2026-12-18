//
// Annex B.8 Component declarations
//

grammar PSS;

// Each comment names the PSS 3.1 Annex B clause of the grammar. B.16 comes before
// B.12, and the annotations of B.1 come last: the order of the imports sets the token
// type of each literal, and a syntax error lists the tokens it expects in token type
// order, so moving an import changes the text of such errors.
import
	PSS_package,				// B.1
	PSS_action_declarations,		// B.2
	PSS_struct_declarations,		// B.3
	PSS_exec,				// B.4
	PSS_functions,				// B.5
	PSS_foreign_procedural_interface,	// B.6
	PSS_procedural_statements,		// B.7
	PSS_component_declaration,		// B.8
	PSS_activity_statements,		// B.9
	PSS_overrides,				// B.10
	PSS_data_declarations,			// B.11
	PSS_behavioral_coverage,		// B.16
	PSS_template,				// B.12
	PSS_data_types,				// B.13
	PSS_constraints,			// B.14
	PSS_coverage,				// B.15
	PSS_conditional_compilation,		// B.17
	PSS_expressions,			// B.18
	PSS_identifier,				// B.19
	PSS_numbers_and_literals,		// B.20
	PSS_additional_lexical_conventions,	// B.21
	PSS_annotations				// B.1
;

model
	: portable_stimulus_description*
;

// Annex B also lists package_declaration and component_declaration here. Both are
// alternatives of package_body_item, and a second way to reach them makes the parser read
// every package and component to its end before it picks one.
portable_stimulus_description
	: package_body_item
;
	

