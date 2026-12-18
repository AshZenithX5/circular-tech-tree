package io.github.ashzenithx5.circulartt;

import arc.Core;
import arc.Events;
import arc.math.Mathf;
import arc.struct.ObjectMap;
import mindustry.Vars;
import mindustry.content.TechTree.TechNode;
import mindustry.game.EventType.ClientLoadEvent;
import mindustry.game.EventType.ResearchEvent;
import mindustry.mod.Mod;
import mindustry.ui.dialogs.ResearchDialog;
import mindustry.ui.dialogs.ResearchDialog.TechTreeNode;

public class CircularTechTreeMod extends Mod{
    private TechNode previousRoot;
    private boolean wasShown;
    private boolean layoutDirty = true;

    @Override
    public void init(){
        Events.on(ClientLoadEvent.class, event -> {
            if(Vars.ui != null && Vars.ui.research != null){
                Vars.ui.research.view.update(this::updateResearchLayout);
            }
        });
        Events.on(ResearchEvent.class, event -> layoutDirty = true);
    }

    private void updateResearchLayout(){
        if(Vars.ui == null || Vars.ui.research == null) return;

        ResearchDialog dialog = Vars.ui.research;
        if(!dialog.isShown()){
            wasShown = false;
            return;
        }

        TechTreeNode root = dialog.root;
        if(root == null) return;

        boolean rootChanged = previousRoot != root.node;
        if(wasShown && !rootChanged && !layoutDirty) return;

        ObjectMap<TechTreeNode, Integer> weights = new ObjectMap<>();
        ObjectMap<Integer, Integer> nodesPerDepth = new ObjectMap<>();
        int maxDepth = countTree(root, 0, weights, nodesPerDepth);
        float[] radii = new float[maxDepth + 1];
        for(int depth = 1; depth <= maxDepth; depth++){
            int count = nodesPerDepth.get(depth, 1);
            radii[depth] = Math.max(depth * 110f, count * 72f / Mathf.PI2);
        }

        positionTree(root, 0, -Mathf.PI * 1.5f, Mathf.PI2, weights, radii);

        float extent = radii[maxDepth] + dialog.nodeSize / 2f;
        dialog.bounds.set(-extent, -extent, extent * 2f, extent * 2f);

        if(!wasShown || rootChanged){
            float availableWidth = Core.graphics.getWidth() * 0.85f;
            float availableHeight = Core.graphics.getHeight() * 0.72f;
            float scale = Math.min(availableWidth, availableHeight) / (extent * 2f);
            dialog.view.setScale(Mathf.clamp(scale, 0.25f, 1f));
            dialog.view.panX = 0f;
            dialog.view.panY = 0f;
            dialog.view.setOrigin(arc.util.Align.center);
            dialog.view.setTransform(true);
            previousRoot = root.node;
        }

        layoutDirty = false;
        wasShown = true;
    }

    private int countTree(TechTreeNode node, int depth, ObjectMap<TechTreeNode, Integer> weights,
                          ObjectMap<Integer, Integer> nodesPerDepth){
        nodesPerDepth.put(depth, nodesPerDepth.get(depth, 0) + 1);
        int weight = 0;
        int maxDepth = depth;
        for(TechTreeNode child : node.children){
            maxDepth = Math.max(maxDepth, countTree(child, depth + 1, weights, nodesPerDepth));
            weight += weights.get(child, 1);
        }
        weights.put(node, Math.max(weight, 1));
        return maxDepth;
    }

    private void positionTree(TechTreeNode node, int depth, float startAngle, float angleSpan,
                              ObjectMap<TechTreeNode, Integer> weights, float[] radii){
        float angle = startAngle + angleSpan / 2f;
        float radius = radii[depth];
        node.x = Mathf.cos(angle) * radius;
        node.y = Mathf.sin(angle) * radius;

        int totalWeight = weights.get(node, 1);
        float cursor = startAngle;
        for(TechTreeNode child : node.children){
            float childSpan = angleSpan * weights.get(child, 1) / totalWeight;
            positionTree(child, depth + 1, cursor, childSpan, weights, radii);
            cursor += childSpan;
        }
    }
}
