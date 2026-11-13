//
// B.1 Package declarations: annotations
//


grammar PSS_annotations;

// PSS 3.1 Annex B.19 defines neither annotation_identifier nor
// annotation_type_identifier; they read as identifier and type_identifier.
annotation_declaration
	: 'annotation' identifier
	  template_param_decl_list? annotation_super_spec? '{' annotation_body_item* '}'
;

annotation_super_spec
	: ':' type_identifier
;

annotation_body_item
	: annotation_attr_field
	| compile_assert_stmt
	| annotation_body_compile_if
	| annotation_usage annotation_body_item
	| stmt_terminator
;

annotation_attr_field
	: ('static' 'const')? data_declaration
;

annotation_body_compile_if
	: 'compile' 'if' '(' constant_expression ')'
	  annotation_body_compile_if_item ('else' annotation_body_compile_if_item)?
;

annotation_body_compile_if_item
	: '{' annotation_body_item* '}'
;

// A '{' after the type starts the parameter list only when a '.' follows it; otherwise
// it starts the annotated element, such as the block of '@a { x = 1; }'.
annotation_usage
	: '@' type_identifier annotation_params_list?
;

annotation_params_list
	: '{' annotation_param_item (',' annotation_param_item)* '}'
;

annotation_param_item
	: '.' identifier '=' constant_expression
;
