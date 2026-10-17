package com.analytics.alert;

import com.analytics.alert.check.Conditions;
import com.analytics.alert.rule.AlertRule.Condition;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ConditionsTest {

    @Test
    void limitsAndChanges() {
        assertThat(Conditions.met(Condition.ABOVE, 100, 100.5, null)).isTrue();
        assertThat(Conditions.met(Condition.ABOVE, 100, 100, null)).isFalse();
        assertThat(Conditions.met(Condition.BELOW, 100, 99, null)).isTrue();
        assertThat(Conditions.met(Condition.EQUALS, 0.3, 0.1 + 0.2, null)).isTrue();
        assertThat(Conditions.met(Condition.INCREASES_BY, 20, 130, 100.0)).isTrue();
        assertThat(Conditions.met(Condition.INCREASES_BY, 20, 110, 100.0)).isFalse();
        assertThat(Conditions.met(Condition.DECREASES_BY, 10, 85, 100.0)).isTrue();
        assertThat(Conditions.met(Condition.DECREASES_BY, 10, 85, null)).isFalse(); // nothing to compare with yet
        assertThat(Conditions.met(Condition.INCREASES_BY, 10, 5, 0.0)).isFalse();  // no percentage from zero
    }

    @Test
    void messagesReadNaturally() {
        assertThat(Conditions.describe(Condition.ABOVE, 10000, 12500.5, null)).isEqualTo("is 12,500.5, above your limit of 10,000");
        assertThat(Conditions.describe(Condition.DECREASES_BY, 10, 80, 100.0)).isEqualTo("fell 20% to 80 (from 100)");
        assertThat(Conditions.rule(Condition.INCREASES_BY, 15)).isEqualTo("rises by 15% or more");
    }
}
