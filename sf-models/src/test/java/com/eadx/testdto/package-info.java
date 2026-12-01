/**
 * Small hand-written Salesforce DTOs for the generator tests.
 * <p>
 * The generators scan a package (and its sub-packages) for subclasses of
 * {@link org.apache.camel.component.salesforce.api.dto.AbstractDescribedSObjectBase}, so every scenario lives in its
 * own package and the tests do not depend on the fields of the real Salesforce org. Types that a scenario references
 * but must not scan live in {@code shared}.
 */
package com.eadx.testdto;
