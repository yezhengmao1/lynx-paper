package opt.Algorithm;

import opt.Common.*;

import java.util.*;
import java.util.concurrent.*;

public class HybridScheduler_v6_2 {

    
    private static final ExecutorService executor = Executors.newFixedThreadPool(
            Runtime.getRuntime().availableProcessors()
    );

    
    
    private static class FastGraph {
        DAGNode[] nodes;
        int[][] successors;  
        int[][] predecessors; 
        int[][] edgeCosts;    
        int[] inDegrees;      
        int[] costs;          
        int[] resourceTypes;  
        double[] upwardRanks; 

        
        Map<String, Integer> uuidToIndex;
        Map<Integer, String> indexToUuid;
        Map<String, Integer> typeToId;
        Map<Integer, String> idToType;

        
        int[] resourceAvailableTimes;

        public FastGraph(DAGGraph graph) {
            int n = graph.nodes.size();
            nodes = new DAGNode[n];
            uuidToIndex = new HashMap<>(n);
            indexToUuid = new HashMap<>(n);

            
            for (int i = 0; i < n; i++) {
                DAGNode node = graph.nodes.get(i);
                uuidToIndex.put(node.uuid, i);
                indexToUuid.put(i, node.uuid);
                nodes[i] = node;
            }

            
            Set<String> types = new HashSet<>();
            for (DAGNode node : graph.nodes) {
                types.add(node.typename);
            }

            typeToId = new HashMap<>();
            idToType = new HashMap<>();
            int typeId = 0;
            for (String type : types) {
                typeToId.put(type, typeId);
                idToType.put(typeId, type);
                typeId++;
            }

            resourceAvailableTimes = new int[types.size()];

            
            costs = new int[n];
            resourceTypes = new int[n];
            for (int i = 0; i < n; i++) {
                DAGNode node = nodes[i];
                costs[i] = node.cost;
                resourceTypes[i] = typeToId.get(node.typename);
            }

            
            successors = new int[n][];
            predecessors = new int[n][];
            edgeCosts = new int[n][n];
            inDegrees = new int[n];

            
            List<Integer>[] succList = new List[n];
            List<Integer>[] predList = new List[n];
            for (int i = 0; i < n; i++) {
                succList[i] = new ArrayList<>();
                predList[i] = new ArrayList<>();
            }

            
            for (DAGEdge edge : graph.edges) {
                int fromIdx = uuidToIndex.get(edge.from);
                int toIdx = uuidToIndex.get(edge.to);

                succList[fromIdx].add(toIdx);
                predList[toIdx].add(fromIdx);
                edgeCosts[fromIdx][toIdx] = edge.cost;
                inDegrees[toIdx]++;
            }

            
            for (int i = 0; i < n; i++) {
                successors[i] = succList[i].stream().mapToInt(Integer::intValue).toArray();
                predecessors[i] = predList[i].stream().mapToInt(Integer::intValue).toArray();
            }

            
            upwardRanks = new double[n];
            Arrays.fill(upwardRanks, -1); 
            for (int i = 0; i < n; i++) {
                computeUpwardRank(i);
            }
        }

        private double computeUpwardRank(int nodeIdx) {
            if (upwardRanks[nodeIdx] >= 0) {
                return upwardRanks[nodeIdx];
            }

            double maxSuccRank = 0;
            for (int succIdx : successors[nodeIdx]) {
                double succRank = computeUpwardRank(succIdx);
                double rank = edgeCosts[nodeIdx][succIdx] + succRank;
                if (rank > maxSuccRank) {
                    maxSuccRank = rank;
                }
            }

            double nodeRank = costs[nodeIdx] + maxSuccRank;
            upwardRanks[nodeIdx] = nodeRank;
            return nodeRank;
        }
    }

    
    private static class ScheduleState {
        int[] startTimes;
        int[] finishTimes;
        int[] resourceAvailableTimes;
        boolean[] scheduled;
        int[] inDegrees;
        FastGraph graph;

        
        public ScheduleState(FastGraph graph) {
            int n = graph.nodes.length;
            this.graph = graph;

            startTimes = new int[n];
            finishTimes = new int[n];
            scheduled = new boolean[n];
            inDegrees = Arrays.copyOf(graph.inDegrees, n);
            resourceAvailableTimes = new int[graph.typeToId.size()]; 
        }

        
        public ScheduleState(ScheduleState other) {
            graph = other.graph;
            startTimes = Arrays.copyOf(other.startTimes, other.startTimes.length);
            finishTimes = Arrays.copyOf(other.finishTimes, other.finishTimes.length);
            resourceAvailableTimes = Arrays.copyOf(other.resourceAvailableTimes, other.resourceAvailableTimes.length);
            scheduled = Arrays.copyOf(other.scheduled, other.scheduled.length);
            inDegrees = Arrays.copyOf(other.inDegrees, other.inDegrees.length);
        }

        
        public int computeEarliestStartTime(int nodeIdx) {
            int earliestStart = 0;

            
            for (int predIdx : graph.predecessors[nodeIdx]) {
                int predFinish = finishTimes[predIdx];
                int edgeCost = graph.edgeCosts[predIdx][nodeIdx];
                int arrivalTime = predFinish + edgeCost;
                if (arrivalTime > earliestStart) {
                    earliestStart = arrivalTime;
                }
            }

            
            int resourceType = graph.resourceTypes[nodeIdx];
            int resourceAvailableTime = resourceAvailableTimes[resourceType];

            if (graph.costs[nodeIdx] == 0) {
                return earliestStart; 
            } else {
                return Math.max(earliestStart, resourceAvailableTime);
            }
        }

        
        public void scheduleNode(int nodeIdx, int startTime) {
            int cost = graph.costs[nodeIdx];
            int finishTime = startTime + cost;
            int resourceType = graph.resourceTypes[nodeIdx];

            startTimes[nodeIdx] = startTime;
            finishTimes[nodeIdx] = finishTime;

            
            if (cost > 0) { 
                resourceAvailableTimes[resourceType] = finishTime;
            }

            scheduled[nodeIdx] = true;

            
            for (int succIdx : graph.successors[nodeIdx]) {
                inDegrees[succIdx]--;
            }
        }

        
        public int getMakespan() {
            int makespan = 0;
            for (int finish : finishTimes) {
                if (finish > makespan) {
                    makespan = finish;
                }
            }
            return makespan;
        }

        
        public List<Integer> getReadyZeroCostNodes() {
            List<Integer> result = new ArrayList<>();
            for (int i = 0; i < scheduled.length; i++) {
                if (!scheduled[i] && inDegrees[i] == 0 && graph.costs[i] == 0) {
                    result.add(i);
                }
            }
            return result;
        }

        
        public List<Integer> getReadyNormalNodes() {
            List<Integer> result = new ArrayList<>();
            for (int i = 0; i < scheduled.length; i++) {
                if (!scheduled[i] && inDegrees[i] == 0 && graph.costs[i] > 0) {
                    result.add(i);
                }
            }
            return result;
        }

        
        public boolean isCompleted() {
            for (boolean s : scheduled) {
                if (!s) return false;
            }
            return true;
        }
    }

    
    private static int simulateGreedySchedule(ScheduleState state) {
        
        while (!state.isCompleted()) {
            
            List<Integer> zeroCostNodes = state.getReadyZeroCostNodes();
            for (int nodeIdx : zeroCostNodes) {
                int startTime = state.computeEarliestStartTime(nodeIdx);
                state.scheduleNode(nodeIdx, startTime);
            }

            if (state.isCompleted()) break;

            
            List<Integer> readyNodes = state.getReadyNormalNodes();
            if (readyNodes.isEmpty()) break; 

            
            int[] earliestStartTimes = new int[readyNodes.size()];
            int[] earliestFinishTimes = new int[readyNodes.size()];

            for (int i = 0; i < readyNodes.size(); i++) {
                int nodeIdx = readyNodes.get(i);
                int est = state.computeEarliestStartTime(nodeIdx);
                int eft = est + state.graph.costs[nodeIdx];
                earliestStartTimes[i] = est;
                earliestFinishTimes[i] = eft;
            }

            
            double maxPriority = Double.NEGATIVE_INFINITY;
            int bestNodeIdx = -1;
            int bestNodePosition = -1;

            for (int i = 0; i < readyNodes.size(); i++) {
                int nodeIdx = readyNodes.get(i);
                double rank = state.graph.upwardRanks[nodeIdx];
                
                double priority = rank - earliestFinishTimes[i];
                if (priority > maxPriority) {
                    maxPriority = priority;
                    bestNodeIdx = nodeIdx;
                    bestNodePosition = i;
                }
            }

            if (bestNodeIdx != -1) {
                
                state.scheduleNode(bestNodeIdx, earliestStartTimes[bestNodePosition]);
            }
        }

        
        return state.getMakespan();
    }

    public static List<ScheduleResult> scheduleDAG(DAGGraph graph) {
        
        FastGraph fastGraph = new FastGraph(graph);
        ScheduleState state = new ScheduleState(fastGraph);

        
        int totalNodes = fastGraph.nodes.length;
        int scheduledCount = 0;
        int lastReportedMilestone = 0;

        
        long startTimeAlgo = System.currentTimeMillis();

        
        while (!state.isCompleted()) {
            
            List<Integer> zeroCostNodes = state.getReadyZeroCostNodes();
            for (int nodeIdx : zeroCostNodes) {
                int startTime = state.computeEarliestStartTime(nodeIdx);
                state.scheduleNode(nodeIdx, startTime);
                scheduledCount++;
            }

            if (state.isCompleted()) break;

            
            List<Integer> readyNodes = state.getReadyNormalNodes();
            if (readyNodes.isEmpty()) continue;

            
            Map<Integer, Integer> earliestStartTimes = new HashMap<>();
            Map<Integer, Integer> earliestFinishTimes = new HashMap<>();

            for (int nodeIdx : readyNodes) {
                int est = state.computeEarliestStartTime(nodeIdx);
                earliestStartTimes.put(nodeIdx, est);
                earliestFinishTimes.put(nodeIdx, est + fastGraph.costs[nodeIdx]);
            }

            
            int topK = Parameter.topK;
            readyNodes.sort((a, b) -> {
                double priorityA = fastGraph.upwardRanks[a] - earliestFinishTimes.get(a);
                double priorityB = fastGraph.upwardRanks[b] - earliestFinishTimes.get(b);
                return Double.compare(priorityB, priorityA); 
            });

            if (readyNodes.size() > topK) {
                readyNodes = readyNodes.subList(0, topK);
            }

            
            List<Callable<Pair<Integer, Integer>>> tasks = new ArrayList<>();
            for (int candidateIdx : readyNodes) {
                tasks.add(() -> {
                    
                    ScheduleState simState = new ScheduleState(state);

                    
                    int est = earliestStartTimes.get(candidateIdx);
                    simState.scheduleNode(candidateIdx, est);

                    
                    int makespan = simulateGreedySchedule(simState);
                    return new Pair<>(candidateIdx, makespan);
                });
            }

            int bestNodeIdx = -1;
            int bestMakespan = Integer.MAX_VALUE;

            try {
                List<Future<Pair<Integer, Integer>>> futures = executor.invokeAll(tasks);

                for (Future<Pair<Integer, Integer>> f : futures) {
                    Pair<Integer, Integer> res = f.get();
                    if (res.second < bestMakespan) {
                        bestMakespan = res.second;
                        bestNodeIdx = res.first;
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
            }

            
            if (bestNodeIdx != -1) {
                int realEst = earliestStartTimes.get(bestNodeIdx);
                state.scheduleNode(bestNodeIdx, realEst);
                scheduledCount++;

                
                if (Parameter.DEBUG && scheduledCount >= lastReportedMilestone + 100) {
                    lastReportedMilestone = (scheduledCount / 100) * 100; 
                    long currentTime = System.currentTimeMillis();
                    double elapsedSeconds = (currentTime - startTimeAlgo) / 1000.0;
                    System.out.println("已调度: " + scheduledCount + "/" + totalNodes + " (" +
                            String.format("%.2f", elapsedSeconds) + "s)");
                }
            }
        }

        
        List<ScheduleResult> results = new ArrayList<>();
        for (int i = 0; i < fastGraph.nodes.length; i++) {
            DAGNode node = fastGraph.nodes[i];
            String uuid = fastGraph.indexToUuid.get(i);
            int startTime = state.startTimes[i];
            int finishTime = state.finishTimes[i];
            results.add(new ScheduleResult(uuid, node.name, node.typename, startTime, finishTime));
        }

        
        if (Parameter.DEBUG) {
            long endTime = System.currentTimeMillis();
            double totalElapsedSeconds = (endTime - startTimeAlgo) / 1000.0;
            System.out.println("调度完成，总运行时间: " + String.format("%.2f", totalElapsedSeconds) + "s");
        }

        
        results.sort(Comparator.comparingInt(r -> r.startTime));


        return results;
    }

    
    private static class Pair<A, B> {
        public final A first;
        public final B second;

        public Pair(A first, B second) {
            this.first = first;
            this.second = second;
        }
    }
}
