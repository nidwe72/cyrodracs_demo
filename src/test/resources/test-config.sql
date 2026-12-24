-- Test-only configuration of the demo (playground model v5 section 3,
-- decision DT: only where no real form of the demo fits).
--
-- Applied by the framework's TestDatabaseSession (cyrodracs-test-support,
-- surefire property test.config.sql in pom.xml) to the test database it
-- builds from the dump db/demo.sql on every test run. Never in the dump and
-- never in the dev database. The rows sit under the menu group "Framework
-- tests" (tTests) and in forms, providers, renderers and expressions whose
-- codes start with a "t" and a capital letter.
--
-- Rules (as photracs' photracs_tests_ui/snapshot/test-config.sql):
-- - Rows use ids >= 100000. Everything in that range is deleted first,
--   so the file can be applied to the same database again. The configuration
--   tree is read in id order, so the ids give the order of elements,
--   columns and views.
-- - Types are looked up by code (app_config_type.code), never by id.
--   A row whose type does not exist is not inserted; TestDatabaseSession
--   compares the row count (the check query at the end).
-- - Parent -1 means the root AppConfig node.
-- - Every form element has its Editable row: dotted bindings false (except
--   the one that writes through on purpose), others true.
-- - Elements refer to providers, renderers, forms and expressions by code.
-- - A statement ends at a line ending in ';' (TestDatabaseSession splits
--   there), so every expression body is one line.
--
-- Used by (model v5 section 3): tFields: FormValuesEndToEndTest,
-- EditabilityTest, GuideFindingsTest; tLevel5: a UI test (deep menu);
-- tExpressionProviderList: ListViewExpressionFilterTest,
-- StoredExpressionsCompileTest; tSearch: SearchableSelectTest; tValidity and
-- tLockedPrice: ValidityRuleTest; tFilterValues and tListValue:
-- FilteredEntitySelectEndToEndTest (FB10 and FB8 fixed); tLabel, tLabelList
-- and tLabels: LabelRenderingTest; tDeepFilter and tDeepFilterList: a filter six
-- groups deep (DeepTreesTest, B3). The demo's TestConfigurationTests checks the rows themselves.

DELETE FROM app_config_object WHERE id >= 100000;

CREATE TEMP TABLE test_config_rows (
    id INTEGER PRIMARY KEY,
    code TEXT NOT NULL,
    enum_value TEXT,
    parent INTEGER NOT NULL,
    type TEXT NOT NULL
);

INSERT INTO test_config_rows (id, code, enum_value, parent, type) VALUES
-- Form tFields on employments: a number read through a dotted binding
-- (locked, reloads when the employer changes), a dotted binding that writes
-- through to the employer (editable on purpose: the config editor warns about
-- it) and a text area.
(100000, 'tFields', NULL, -1, 'DataForm'),
(100001, 'tFields_entity', 'EMPLOYMENT', 100000, 'DataFormEntityType'),
(100002, 'Framework test fields', NULL, 100000, 'DataFormLabel'),
(100010, 'tEmployer', NULL, 100000, 'DataFormElement'),
(100011, 'tEmployer_type', 'ENTITY_SELECT', 100010, 'DataFormElementType'),
(100012, 'employer', NULL, 100010, 'DataBinding'),
(100013, 'organisations', NULL, 100010, 'EntityProviderRef'),
(100014, 'contactName', NULL, 100010, 'EntityRendererRef'),
(100015, 'true', NULL, 100010, 'Editable'),
(100020, 'tEmployerFounded', NULL, 100000, 'DataFormElement'),
(100021, 'tEmployerFounded_type', 'INPUT_NUMBER', 100020, 'DataFormElementType'),
(100022, 'employer.foundedYear', NULL, 100020, 'DataBinding'),
(100023, 'tEmployer', NULL, 100020, 'ReloadOnChangeOf'),
(100025, 'false', NULL, 100020, 'Editable'),
(100030, 'tEmployerWebsite', NULL, 100000, 'DataFormElement'),
(100031, 'tEmployerWebsite_type', 'INPUT_STRING', 100030, 'DataFormElementType'),
(100032, 'employer.website', NULL, 100030, 'DataBinding'),
(100033, 'tEmployer', NULL, 100030, 'ReloadOnChangeOf'),
(100035, 'true', NULL, 100030, 'Editable'),
(100040, 'tTitle', NULL, 100000, 'DataFormElement'),
(100041, 'tTitle_type', 'TEXTAREA', 100040, 'DataFormElementType'),
(100042, 'jobTitle', NULL, 100040, 'DataBinding'),
(100045, 'true', NULL, 100040, 'Editable'),

-- Form tSearch (no entity, not saved): reference fields over all 249
-- countries (searchable above 50 candidates), once with the renderer
-- countryCaption (search fields name and code) and once with tBareCountryCaption
-- (no search fields: hint SEARCH_WITHOUT_SEARCH_FIELDS), and one over the 6
-- tags (a plain list).
(100100, 'tSearch', NULL, -1, 'DataForm'),
(100102, 'Framework test search', NULL, 100100, 'DataFormLabel'),
(100110, 'tAnyCountry', NULL, 100100, 'DataFormElement'),
(100111, 'tAnyCountry_type', 'ENTITY_SELECT', 100110, 'DataFormElementType'),
(100112, 'allCountries', NULL, 100110, 'EntityProviderRef'),
(100113, 'countryCaption', NULL, 100110, 'EntityRendererRef'),
(100114, 'true', NULL, 100110, 'Editable'),
(100120, 'tCountryBare', NULL, 100100, 'DataFormElement'),
(100121, 'tCountryBare_type', 'ENTITY_SELECT', 100120, 'DataFormElementType'),
(100122, 'allCountries', NULL, 100120, 'EntityProviderRef'),
(100123, 'tBareCountryCaption', NULL, 100120, 'EntityRendererRef'),
(100124, 'true', NULL, 100120, 'Editable'),
(100130, 'tAnyTag', NULL, 100100, 'DataFormElement'),
(100131, 'tAnyTag_type', 'ENTITY_SELECT', 100130, 'DataFormElementType'),
(100132, 'allTags', NULL, 100130, 'EntityProviderRef'),
(100133, 'tagName', NULL, 100130, 'EntityRendererRef'),
(100134, 'true', NULL, 100130, 'Editable'),
(100150, 'tBareCountryCaption', NULL, -1, 'EntityRenderer'),
(100151, 'COUNTRY', 'COUNTRY', 100150, 'EntityRendererEntityType'),
(100152, '{{name}}', NULL, 100150, 'EntityRendererTemplate'),

-- Form tValidity on addresses: a rule on a dropdown (a class: kind OTHER
-- fails with its own message), and a street whose rule and visibility rule
-- crash or give no answer for chosen values (the visibility reads the city,
-- so the street reloads when the city changes).
(100200, 'tValidity', NULL, -1, 'DataForm'),
(100201, 'tValidity_entity', 'ADDRESS', 100200, 'DataFormEntityType'),
(100202, 'Framework test validity', NULL, 100200, 'DataFormLabel'),
(100210, 'tVType', NULL, 100200, 'DataFormElement'),
(100211, 'tVType_type', 'SELECT', 100210, 'DataFormElementType'),
(100212, 'type', NULL, 100210, 'DataBinding'),
(100215, 'true', NULL, 100210, 'Editable'),
(100216, 'tVTypeRule', NULL, 100210, 'ValidityRule'),
(100217, 'tTypeNotOther', NULL, 100216, 'ValidityExpressionRef'),
(100220, 'tVCity', NULL, 100200, 'DataFormElement'),
(100221, 'tVCity_type', 'INPUT_STRING', 100220, 'DataFormElementType'),
(100222, 'city', NULL, 100220, 'DataBinding'),
(100225, 'true', NULL, 100220, 'Editable'),
(100230, 'tVStreet', NULL, 100200, 'DataFormElement'),
(100231, 'tVStreet_type', 'INPUT_STRING', 100230, 'DataFormElementType'),
(100232, 'street', NULL, 100230, 'DataBinding'),
(100233, 'tVCity', NULL, 100230, 'ReloadOnChangeOf'),
(100235, 'true', NULL, 100230, 'Editable'),
(100236, 'tVStreetRule', NULL, 100230, 'ValidityRule'),
(100237, 'tStreetCheck', NULL, 100236, 'ValidityExpressionRef'),
(100238, 'tVStreetVisible', NULL, 100230, 'VisibilityRule'),
(100239, 'tStreetVisibleByCity', NULL, 100238, 'VisibilityExpressionRef'),

-- Form tLockedPrice on events: a locked capacity (Editable false and an
-- editability rule that never allows it) with a rule that always fails: the
-- rule of a locked field is skipped. The description keeps the form editable.
(100300, 'tLockedPrice', NULL, -1, 'DataForm'),
(100301, 'tLockedPrice_entity', 'EVENT', 100300, 'DataFormEntityType'),
(100302, 'Framework test locked field', NULL, 100300, 'DataFormLabel'),
(100310, 'tCapacity', NULL, 100300, 'DataFormElement'),
(100311, 'tCapacity_type', 'INPUT_NUMBER', 100310, 'DataFormElementType'),
(100312, 'capacity', NULL, 100310, 'DataBinding'),
(100313, 'tCapacityLocked', NULL, 100310, 'EditabilityRule'),
(100314, 'tNeverEditable', NULL, 100313, 'EditabilityExpressionRef'),
(100315, 'false', NULL, 100310, 'Editable'),
(100316, 'tCapacityRule', NULL, 100310, 'ValidityRule'),
(100317, 'tAlwaysInvalid', NULL, 100316, 'ValidityExpressionRef'),
(100320, 'tDescription', NULL, 100300, 'DataFormElement'),
(100321, 'tDescription_type', 'TEXTAREA', 100320, 'DataFormElementType'),
(100322, 'description', NULL, 100320, 'DataBinding'),
(100325, 'true', NULL, 100320, 'Editable'),

-- Filter values computed by expressions. Form tFilterValues on events: the
-- venue select's provider compares the address's contact with a SCALAR_VALUE
-- snippet (the organiser of the event's series). The provider has no
-- FilterInjectableRef, only the expression in its condition; the select still
-- hands it the form (FB10, fixed in 0.4.0). Form tListValue (no
-- entity, not saved: an event has no tags, and an element without binding
-- in a form with an entity is checked as an attribute of its code): the tag
-- select's provider takes the tag ids from a LIST_VALUE snippet with the
-- operator IN: the list goes into IN's values (FB8, fixed in 0.4.0; was model
-- v5 gap 5): VIP and Press.
(100400, 'tFilterValues', NULL, -1, 'DataForm'),
(100401, 'tFilterValues_entity', 'EVENT', 100400, 'DataFormEntityType'),
(100402, 'Framework test filter values', NULL, 100400, 'DataFormLabel'),
(100410, 'tVenueScalar', NULL, 100400, 'DataFormElement'),
(100411, 'tVenueScalar_type', 'ENTITY_SELECT', 100410, 'DataFormElementType'),
(100412, 'venue', NULL, 100410, 'DataBinding'),
(100413, 'tVenuesByScalar', NULL, 100410, 'EntityProviderRef'),
(100414, 'addressCaption', NULL, 100410, 'EntityRendererRef'),
(100415, 'true', NULL, 100410, 'Editable'),
(100430, 'tListValue', NULL, -1, 'DataForm'),
(100432, 'Framework test list value', NULL, 100430, 'DataFormLabel'),
(100440, 'tTagsByList', NULL, 100430, 'DataFormElement'),
(100441, 'tTagsByList_type', 'ENTITY_SELECT', 100440, 'DataFormElementType'),
(100442, 'tTagsByListValue', NULL, 100440, 'EntityProviderRef'),
(100443, 'tagName', NULL, 100440, 'EntityRendererRef'),
(100444, 'true', NULL, 100440, 'Editable'),
(100450, 'tVenuesByScalar', NULL, -1, 'EntityProvider'),
(100451, 'ADDRESS', 'ADDRESS', 100450, 'EntityProviderEntityType'),
(100452, 'ofOrganiser', NULL, 100450, 'FilterNode'),
(100453, 'COMPARISON', 'COMPARISON', 100452, 'FilterNodeType'),
(100454, 'contact.id', NULL, 100452, 'FilterField'),
(100455, 'EQUALS', 'EQUALS', 100452, 'FilterOperator'),
(100456, 'tOrganiserIdScalar', NULL, 100452, 'FilterExpressionRef'),
(100460, 'tTagsByListValue', NULL, -1, 'EntityProvider'),
(100461, 'TAG', 'TAG', 100460, 'EntityProviderEntityType'),
(100462, 'idInList', NULL, 100460, 'FilterNode'),
(100463, 'COMPARISON', 'COMPARISON', 100462, 'FilterNodeType'),
(100464, 'id', NULL, 100462, 'FilterField'),
(100465, 'IN', 'IN', 100462, 'FilterOperator'),
(100466, 'tTagIdsList', NULL, 100462, 'FilterExpressionRef'),

-- Expressions of the test forms.
(100500, 'tTypeNotOther', NULL, -1, 'Expression'),
(100501, 'INJECTABLE_CLASS', 'INJECTABLE_CLASS', 100500, 'ExpressionType'),
(100502, 'BOOLEAN_VALUE', 'BOOLEAN_VALUE', 100500, 'InjectableBaseClass'),
(100503, 'private String message; @Override public void execute() { Address a = (Address) getInjectionContext().getEditorEntity(); message = "Choose a type other than OTHER."; setResult(a == null || a.getType() != AddressType.OTHER); } @Override public String getMessage() { return message; }', NULL, 100500, 'ExpressionBody'),
(100504, 'Test: the address type must not be OTHER (a rule on a dropdown, a class with its own message)', NULL, 100500, 'ExpressionDescription'),
(100510, 'tStreetCheck', NULL, -1, 'Expression'),
(100511, 'INJECTABLE_CLASS', 'INJECTABLE_CLASS', 100510, 'ExpressionType'),
(100512, 'BOOLEAN_VALUE', 'BOOLEAN_VALUE', 100510, 'InjectableBaseClass'),
(100513, 'private String message; @Override public void execute() { Address a = (Address) getInjectionContext().getEditorEntity(); String s = a == null ? null : a.getStreet(); if ("crash".equals(s)) throw new IllegalStateException("street rule crashed"); if ("none".equals(s)) return; message = "Street " + s + " is not allowed."; setResult(!"bad".equals(s)); } @Override public String getMessage() { return message; }', NULL, 100510, 'ExpressionBody'),
(100514, 'Test: crashes on crash, no answer on none, false on bad (message computed in execute)', NULL, 100510, 'ExpressionDescription'),
(100520, 'tStreetVisibleByCity', NULL, -1, 'Expression'),
(100521, 'INJECTABLE_SNIPPET', 'INJECTABLE_SNIPPET', 100520, 'ExpressionType'),
(100522, 'BOOLEAN_VALUE', 'BOOLEAN_VALUE', 100520, 'InjectableBaseClass'),
(100523, 'Address a = (Address) getInjectionContext().getEditorEntity(); String c = a == null ? null : a.getCity(); if (c != null && c.startsWith("visCrash")) throw new IllegalStateException("visibility crashed"); if (c != null && c.startsWith("visNone")) return; setResult(true);', NULL, 100520, 'ExpressionBody'),
(100524, 'Test: the street shows, except that the rule crashes for a city starting with visCrash and gives no answer for one starting with visNone', NULL, 100520, 'ExpressionDescription'),
(100530, 'tNeverEditable', NULL, -1, 'Expression'),
(100531, 'INJECTABLE_SNIPPET', 'INJECTABLE_SNIPPET', 100530, 'ExpressionType'),
(100532, 'BOOLEAN_VALUE', 'BOOLEAN_VALUE', 100530, 'InjectableBaseClass'),
(100533, 'setResult(false);', NULL, 100530, 'ExpressionBody'),
(100534, 'Test: never editable (a locked field)', NULL, 100530, 'ExpressionDescription'),
(100540, 'tAlwaysInvalid', NULL, -1, 'Expression'),
(100541, 'INJECTABLE_SNIPPET', 'INJECTABLE_SNIPPET', 100540, 'ExpressionType'),
(100542, 'BOOLEAN_VALUE', 'BOOLEAN_VALUE', 100540, 'InjectableBaseClass'),
(100543, 'setResult(false);', NULL, 100540, 'ExpressionBody'),
(100544, 'Test: always invalid (on a locked field it is skipped)', NULL, 100540, 'ExpressionDescription'),
(100550, 'tOrganiserIdScalar', NULL, -1, 'Expression'),
(100551, 'INJECTABLE_SNIPPET', 'INJECTABLE_SNIPPET', 100550, 'ExpressionType'),
(100552, 'SCALAR_VALUE', 'SCALAR_VALUE', 100550, 'InjectableBaseClass'),
(100553, 'Event e = (Event) getInjectionContext().getEditorEntity(); setResult(e == null || e.getSeries() == null || e.getSeries().getOrganiser() == null ? null : e.getSeries().getOrganiser().getId());', NULL, 100550, 'ExpressionBody'),
(100554, 'Test: the id of the organiser of the event''s series, a SCALAR_VALUE snippet (filter value of tVenuesByScalar)', NULL, 100550, 'ExpressionDescription'),
(100560, 'tTagIdsList', NULL, -1, 'Expression'),
(100561, 'INJECTABLE_SNIPPET', 'INJECTABLE_SNIPPET', 100560, 'ExpressionType'),
(100562, 'LIST_VALUE', 'LIST_VALUE', 100560, 'InjectableBaseClass'),
(100563, 'List ids = new ArrayList(); ids.add(Long.valueOf(1)); ids.add(Long.valueOf(2)); setResult(ids);', NULL, 100560, 'ExpressionBody'),
(100564, 'Test: the tag ids 1 and 2, a LIST_VALUE snippet for the operator IN of tTagsByListValue (VIP and Press)', NULL, 100560, 'ExpressionDescription'),

-- Menu group "Framework tests" (last in the menu: highest ids).
(100600, 'tTests', NULL, -1, 'ViewNode'),
(100601, 'tTests_type', 'GROUP', 100600, 'ViewNodeType'),
(100602, 'Framework tests', NULL, 100600, 'ViewNodeLabel'),

-- The list of employments opening tFields.
(100610, 'tFieldsList', NULL, 100600, 'ViewNode'),
(100611, 'tFieldsList_type', 'ENTITY_LIST', 100610, 'ViewNodeType'),
(100612, 'Test fields', NULL, 100610, 'ViewNodeLabel'),
(100613, 'allEmployments', NULL, 100610, 'ViewNodeProviderRef'),
(100614, 'tFields', NULL, 100610, 'ViewNodeDataFormRef'),
(100615, 'col_title', NULL, 100610, 'TableColumn'),
(100616, 'jobTitle', NULL, 100615, 'TableColumnKey'),
(100617, 'Job title', NULL, 100615, 'TableColumnHeader'),
(100618, 'col_employer', NULL, 100610, 'TableColumn'),
(100619, 'employer', NULL, 100618, 'TableColumnKey'),
(100620, 'Employer', NULL, 100618, 'TableColumnHeader'),
(100621, 'contactName', NULL, 100618, 'TableColumnRendererRef'),

-- A deep menu: with "Framework tests" five nested groups, then the list
-- tLevel5 of all contacts.
(100630, 'tMenu', NULL, 100600, 'ViewNode'),
(100631, 'tMenu_type', 'GROUP', 100630, 'ViewNodeType'),
(100632, 'Level 1', NULL, 100630, 'ViewNodeLabel'),
(100640, 'tLevel2', NULL, 100630, 'ViewNode'),
(100641, 'tLevel2_type', 'GROUP', 100640, 'ViewNodeType'),
(100642, 'Level 2', NULL, 100640, 'ViewNodeLabel'),
(100650, 'tLevel3', NULL, 100640, 'ViewNode'),
(100651, 'tLevel3_type', 'GROUP', 100650, 'ViewNodeType'),
(100652, 'Level 3', NULL, 100650, 'ViewNodeLabel'),
(100660, 'tLevel4', NULL, 100650, 'ViewNode'),
(100661, 'tLevel4_type', 'GROUP', 100660, 'ViewNodeType'),
(100662, 'Level 4', NULL, 100660, 'ViewNodeLabel'),
(100670, 'tLevel5', NULL, 100660, 'ViewNode'),
(100671, 'tLevel5_type', 'ENTITY_LIST', 100670, 'ViewNodeType'),
(100672, 'Level 5', NULL, 100670, 'ViewNodeLabel'),
(100673, 'allContacts', NULL, 100670, 'ViewNodeProviderRef'),
(100674, 'contactForm', NULL, 100670, 'ViewNodeDataFormRef'),
(100675, 'col_name', NULL, 100670, 'TableColumn'),
(100676, 'name', NULL, 100675, 'TableColumnKey'),
(100677, 'Name', NULL, 100675, 'TableColumnHeader'),

-- A list view on addressesOfEmployer, a provider with an expression filter:
-- list views ignore it (warning LIST_VIEW_EXPRESSION_FILTER).
(100680, 'tExpressionProviderList', NULL, 100600, 'ViewNode'),
(100681, 'tExpressionProviderList_type', 'ENTITY_LIST', 100680, 'ViewNodeType'),
(100682, 'Expression provider', NULL, 100680, 'ViewNodeLabel'),
(100683, 'addressesOfEmployer', NULL, 100680, 'ViewNodeProviderRef'),
(100684, 'col_street', NULL, 100680, 'TableColumn'),
(100685, 'street', NULL, 100684, 'TableColumnKey'),
(100686, 'Street', NULL, 100684, 'TableColumnHeader'),
(100687, 'col_city', NULL, 100680, 'TableColumn'),
(100688, 'city', NULL, 100687, 'TableColumnKey'),
(100689, 'City', NULL, 100687, 'TableColumnHeader'),

-- Labels (bug-fix phase BF1: FB1, FB3, FB6): the renderer tLabel on contacts
-- (a name with & or ', a yes/no section, a method of the entity and the id)
-- in a list column (tLabelList), a table column (form tLabels, table
-- tLabelStaff: the employments of the form's organisation, beside an editable
-- note so the form raises no hint) and through the
-- select, the column picker and pending rows (LabelRenderingTest).
(100690, 'tLabelList', NULL, 100600, 'ViewNode'),
(100691, 'tLabelList_type', 'ENTITY_LIST', 100690, 'ViewNodeType'),
(100692, 'Labels', NULL, 100690, 'ViewNodeLabel'),
(100693, 'allEmployments', NULL, 100690, 'ViewNodeProviderRef'),
(100694, 'col_employer', NULL, 100690, 'TableColumn'),
(100695, 'employer', NULL, 100694, 'TableColumnKey'),
(100696, 'Employer', NULL, 100694, 'TableColumnHeader'),
(100697, 'tLabel', NULL, 100694, 'TableColumnRendererRef'),
(100700, 'tLabel', NULL, -1, 'EntityRenderer'),
(100701, 'CONTACT', 'CONTACT', 100700, 'EntityRendererEntityType'),
(100702, '{{name}}{{#newsletter}} ★{{/newsletter}} · {{displayName}} · #{{id}}', NULL, 100700, 'EntityRendererTemplate'),
(100703, 'name', NULL, 100700, 'EntityRendererSearchField'),
(100704, 'sortByName', NULL, 100700, 'EntityRendererSortField'),
(100705, 'name', NULL, 100704, 'EntityRendererSortFieldField'),
(100706, 'ASC', 'ASC', 100704, 'EntityRendererSortFieldDirection'),
(100710, 'tLabels', NULL, -1, 'DataForm'),
(100711, 'tLabels_entity', 'CONTACT', 100710, 'DataFormEntityType'),
(100712, 'Framework test labels', NULL, 100710, 'DataFormLabel'),
(100714, 'tLabelNote', NULL, 100710, 'DataFormElement'),
(100715, 'tLabelNote_type', 'TEXTAREA', 100714, 'DataFormElementType'),
(100716, 'note', NULL, 100714, 'DataBinding'),
(100717, 'true', NULL, 100714, 'Editable'),
(100720, 'tLabelStaff', NULL, 100710, 'DataFormElement'),
(100721, 'tLabelStaff_type', 'GRID', 100720, 'DataFormElementType'),
(100722, 'allEmployments', NULL, 100720, 'EntityProviderRef'),
(100723, 'false', NULL, 100720, 'Editable'),
(100724, 'employer', NULL, 100720, 'ParentReference'),
(100725, 'col_employer', NULL, 100720, 'GridTableColumn'),
(100726, 'employer', NULL, 100725, 'GridTableColumnKey'),
(100727, 'Employer', NULL, 100725, 'GridTableColumnHeader'),
(100728, 'tLabel', NULL, 100725, 'GridTableColumnRendererRef'),

-- A filter nested deep: tDeepFilter's AND group holds an OR group, and so on,
-- six groups, then the condition euMember = true on level 7 (library gap
-- B3: the web app read filter groups only 5 levels deep); the list
-- tDeepFilterList shows the 27 EU countries. On COUNTRY, not CONTACT: its
-- list opens countryForm, which the browser walk-through walks without the
-- known gap of contactForm.
(100800, 'tDeepFilter', NULL, -1, 'EntityProvider'),
(100801, 'COUNTRY', 'COUNTRY', 100800, 'EntityProviderEntityType'),
(100810, 'tDeep1', NULL, 100800, 'FilterNode'),
(100811, 'AND_GROUP', 'AND_GROUP', 100810, 'FilterNodeType'),
(100820, 'tDeep2', NULL, 100810, 'FilterNode'),
(100821, 'OR_GROUP', 'OR_GROUP', 100820, 'FilterNodeType'),
(100830, 'tDeep3', NULL, 100820, 'FilterNode'),
(100831, 'AND_GROUP', 'AND_GROUP', 100830, 'FilterNodeType'),
(100840, 'tDeep4', NULL, 100830, 'FilterNode'),
(100841, 'OR_GROUP', 'OR_GROUP', 100840, 'FilterNodeType'),
(100850, 'tDeep5', NULL, 100840, 'FilterNode'),
(100851, 'AND_GROUP', 'AND_GROUP', 100850, 'FilterNodeType'),
(100860, 'tDeep6', NULL, 100850, 'FilterNode'),
(100861, 'OR_GROUP', 'OR_GROUP', 100860, 'FilterNodeType'),
(100870, 'isEuMember', NULL, 100860, 'FilterNode'),
(100871, 'COMPARISON', 'COMPARISON', 100870, 'FilterNodeType'),
(100872, 'euMember', NULL, 100870, 'FilterField'),
(100873, 'EQUALS', 'EQUALS', 100870, 'FilterOperator'),
(100874, 'true', NULL, 100870, 'FilterValue'),
(100880, 'tDeepFilterList', NULL, 100600, 'ViewNode'),
(100881, 'tDeepFilterList_type', 'ENTITY_LIST', 100880, 'ViewNodeType'),
(100882, 'Deep filter', NULL, 100880, 'ViewNodeLabel'),
(100883, 'tDeepFilter', NULL, 100880, 'ViewNodeProviderRef'),
(100884, 'col_name', NULL, 100880, 'TableColumn'),
(100885, 'name', NULL, 100884, 'TableColumnKey'),
(100886, 'Name', NULL, 100884, 'TableColumnHeader');

INSERT INTO app_config_object (id, code, enum_value, parent_object_id, type_id)
SELECT r.id, r.code, r.enum_value,
       CASE WHEN r.parent = -1
            THEN (SELECT o.id FROM app_config_object o
                  JOIN app_config_type t ON t.id = o.type_id
                  WHERE o.parent_object_id IS NULL AND t.code = 'AppConfig'
                  ORDER BY o.id LIMIT 1)
            ELSE r.parent END,
       t.id
FROM test_config_rows r
JOIN app_config_type t ON t.code = r.type
ORDER BY r.id;

-- Check: prints "test-config rows <expected> <inserted>". TestDatabaseSession
-- fails when the two numbers differ (a type code that does not exist).
SELECT 'test-config rows',
       (SELECT count(*) FROM test_config_rows),
       (SELECT count(*) FROM app_config_object WHERE id >= 100000);

DROP TABLE test_config_rows;
