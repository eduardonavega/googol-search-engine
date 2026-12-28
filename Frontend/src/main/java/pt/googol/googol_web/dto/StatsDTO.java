package pt.googol.googol_web.dto;

import java.util.List;

public class StatsDTO {
    public List<String> topQueries;
    public List<String> activeBarrels;
    public double averageResponseTimeMs;

    public List<String> getTopQueries() { return topQueries; }
    public void setTopQueries(List<String> topQueries) { this.topQueries = topQueries; }

    public List<String> getActiveBarrels() { return activeBarrels; }
    public void setActiveBarrels(List<String> activeBarrels) { this.activeBarrels = activeBarrels; }

    public double getAverageResponseTimeMs() { return averageResponseTimeMs; }
    public void setAverageResponseTimeMs(double averageResponseTimeMs) { this.averageResponseTimeMs = averageResponseTimeMs; }
}
