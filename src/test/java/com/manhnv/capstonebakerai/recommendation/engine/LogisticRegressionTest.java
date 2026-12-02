package com.manhnv.capstonebakerai.recommendation.engine;

import com.manhnv.capstonebakerai.recommendation.engine.LogisticRegression.Result;
import com.manhnv.capstonebakerai.recommendation.engine.LogisticRegression.Sample;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit test cases for LogisticRegression.train (learn one weight per feature with gradient descent + L2).
 * UTCID numbers match sheet "TrainLogisticRegression" in Report5_Unit Test.
 */
public class LogisticRegressionTest {

    private static List<Sample> repeat(int times, double[] features, int label) {
        List<Sample> samples = new ArrayList<>();
        for (int i = 0; i < times; i++) {
            samples.add(new Sample(features.clone(), label));
        }
        return samples;
    }

    // UTCID01
    @Test
    void train_featureHigherForLikes_shouldGetPositiveWeightAndSeparateTheClasses() {
        List<Sample> samples = new ArrayList<>(repeat(10, new double[]{0.9, 0.5}, 1));
        samples.addAll(repeat(40, new double[]{0.1, 0.5}, 0));

        Result result = LogisticRegression.train(samples);

        assertThat(result.weights()[0]).isPositive();
        assertThat(result.weights()[0]).isGreaterThan(Math.abs(result.weights()[1]));
        assertThat(LogisticRegression.predict(result.weights(), result.bias(), new double[]{0.9, 0.5})).isGreaterThan(0.5);
        assertThat(LogisticRegression.predict(result.weights(), result.bias(), new double[]{0.1, 0.5})).isLessThan(0.5);
        // Start loss is ln 2 at best; it must have dropped.
        assertThat(result.loss()).isLessThan(Math.log(2));
        assertThat(result.iterations()).isBetween(1, 3000);
    }

    // UTCID02
    @Test
    void train_featureHigherForNonLikes_shouldGetNegativeWeight() {
        List<Sample> samples = new ArrayList<>(repeat(10, new double[]{0.1}, 1));
        samples.addAll(repeat(40, new double[]{0.9}, 0));

        Result result = LogisticRegression.train(samples);

        assertThat(result.weights()[0]).isNegative();
    }

    // UTCID03
    @Test
    void train_perfectlySeparable_shouldKeepWeightsFiniteThanksToL2() {
        List<Sample> samples = new ArrayList<>(repeat(5, new double[]{1}, 1));
        samples.addAll(repeat(5, new double[]{0}, 0));

        Result result = LogisticRegression.train(samples);

        assertThat(result.weights()[0]).isFinite().isPositive().isLessThan(50);
        assertThat(result.bias()).isFinite();
        assertThat(result.loss()).isFinite();
    }

    // UTCID04
    @Test
    void train_uninformativeFeatures_shouldStopEarlyWithBaseRateBias() {
        // 1 like and 3 non-likes, every feature 0: nothing to learn, the bias already is the base rate.
        List<Sample> samples = new ArrayList<>(repeat(1, new double[]{0, 0}, 1));
        samples.addAll(repeat(3, new double[]{0, 0}, 0));

        Result result = LogisticRegression.train(samples);

        assertThat(result.weights()).containsExactly(0.0, 0.0);
        assertThat(result.bias()).isCloseTo(Math.log(1.0 / 3), within(1e-12));
        assertThat(result.iterations()).isEqualTo(2);
        assertThat(result.loss()).isCloseTo(-(0.25 * Math.log(0.25) + 0.75 * Math.log(0.75)), within(1e-9));
    }

    // UTCID05
    @Test
    void train_onlyLikes_shouldStartAtZeroBiasAndPushItUp() {
        Result result = LogisticRegression.train(repeat(4, new double[]{0}, 1));

        assertThat(result.bias()).isPositive();
        assertThat(result.weights()).containsExactly(0.0);
    }

    // UTCID06
    @Test
    void train_onlyNonLikes_shouldPushTheBiasDown() {
        Result result = LogisticRegression.train(repeat(4, new double[]{0}, 0));

        assertThat(result.bias()).isNegative();
    }

    // UTCID07
    @Test
    void train_emptySamples_shouldFail() {
        assertThatThrownBy(() -> LogisticRegression.train(List.of()))
                .isInstanceOf(IndexOutOfBoundsException.class);
    }

    // UTCID08
    @Test
    void predict_shouldBeTheSigmoidOfBiasPlusWeightedSum() {
        assertThat(LogisticRegression.predict(new double[]{0}, 0, new double[]{5})).isEqualTo(0.5);
        assertThat(LogisticRegression.predict(new double[]{2}, -1, new double[]{1.5}))
                .isCloseTo(1 / (1 + Math.exp(-2)), within(1e-12));
    }
}
