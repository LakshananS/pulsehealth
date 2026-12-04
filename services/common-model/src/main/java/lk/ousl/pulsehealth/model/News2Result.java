package lk.ousl.pulsehealth.model;

/**
 * Outcome of scoring one reading.
 *
 * @param total          aggregate NEWS2 score
 * @param maxSingle      highest score of any single parameter (a 3 alone is a red flag)
 * @param severity       risk band derived from the two numbers above
 * @param missingParams  how many parameters were not measured (scored as 0)
 */
public record News2Result(int total, int maxSingle, Severity severity, int missingParams) {
}
