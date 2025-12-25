package opt.Utils;

import opt.Common.DAGGraph;
import opt.Common.DAGNode;
import opt.Common.DAGEdge;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class CommunicationEdgePreprocessing {

    
    public static void createCommunicationNodes(DAGGraph graph) {
        
        List<DAGEdge> communicationEdges = new ArrayList<>();
        for (DAGEdge edge : graph.edges) {
            if ("communication".equals(edge.typename)) {
                communicationEdges.add(edge);
            }
        }

        
        for (DAGEdge commEdge : communicationEdges) {
            
            DAGNode fromNode = findNodeByUuid(graph, commEdge.from);
            DAGNode toNode = findNodeByUuid(graph, commEdge.to);

            
            if (fromNode == null || toNode == null) {
                continue;
            }

            
            String mergedUuid   = fromNode.uuid + "_" + toNode.uuid;
            int mergedCost      = fromNode.cost + toNode.cost + commEdge.cost;
            double mergedDemand = Math.max(fromNode.demand, toNode.demand);
            String mergedName   = fromNode.name + "#" + toNode.name
                    + "#" + fromNode.cost + "#" + toNode.cost;
            DAGNode mergedNode  = new DAGNode(mergedUuid,
                    "communication",
                    mergedName,
                    mergedCost,
                    mergedDemand);

            
            for (DAGEdge edge : graph.edges) {
                if (edge.to.equals(fromNode.uuid)) {
                    edge.to = mergedUuid;
                }
            }

            
            for (DAGEdge edge : graph.edges) {
                if (edge.from.equals(toNode.uuid)) {
                    edge.from = mergedUuid;
                }
            }

            
            graph.nodes.remove(fromNode);
            graph.nodes.remove(toNode);

            
            
            Iterator<DAGEdge> edgeIterator = graph.edges.iterator();
            while (edgeIterator.hasNext()) {
                DAGEdge e = edgeIterator.next();
                
                if (e.from.equals(fromNode.uuid)
                        || e.to.equals(fromNode.uuid)
                        || e.from.equals(toNode.uuid)
                        || e.to.equals(toNode.uuid)) {
                    edgeIterator.remove();
                }
            }

            
            graph.nodes.add(mergedNode);

            
             graph.mergedCommunicationNodes.add(mergedNode.name);
        }


    }

    
    private static DAGNode findNodeByUuid(DAGGraph graph, String uuid) {
        for (DAGNode node : graph.nodes) {
            if (node.uuid.equals(uuid)) {
                return node;
            }
        }
        return null;
    }
}
