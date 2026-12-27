package dev.lifesteal.domain;

/**
 * 누적 통계. {@code heartsGained}와 {@code heartsLost}는 사망으로 이동한 하트만 센다. 인출과 사용을 반복해 부풀릴 수 없게 하기
 * 위해서다.
 */
public record PlayerStatistics(
        int kills, int deaths, int heartsGained, int heartsLost, int withdrawals, int revivals, int eliminations) {

    public static final PlayerStatistics NONE = new PlayerStatistics(0, 0, 0, 0, 0, 0, 0);

    public PlayerStatistics plusKill(int gained) {
        return new PlayerStatistics(
                kills + 1, deaths, heartsGained + gained, heartsLost, withdrawals, revivals, eliminations);
    }

    public PlayerStatistics plusDeath(int lost) {
        return new PlayerStatistics(
                kills, deaths + 1, heartsGained, heartsLost + lost, withdrawals, revivals, eliminations);
    }

    public PlayerStatistics plusWithdrawals(int amount) {
        return new PlayerStatistics(
                kills, deaths, heartsGained, heartsLost, withdrawals + amount, revivals, eliminations);
    }

    public PlayerStatistics plusRevival() {
        return new PlayerStatistics(kills, deaths, heartsGained, heartsLost, withdrawals, revivals + 1, eliminations);
    }

    public PlayerStatistics plusElimination() {
        return new PlayerStatistics(kills, deaths, heartsGained, heartsLost, withdrawals, revivals, eliminations + 1);
    }
}
