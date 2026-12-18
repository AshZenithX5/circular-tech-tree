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
import mindustry.world.blocks.units.Reconstructor;
import mindustry.world.blocks.units.UnitFactory;

import java.util.ArrayList;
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

        groupUnitFactories(root);

        ObjectMap<TechTreeNode, Integer> weights = new ObjectMap<>();
        ObjectMap<TechTreeNode, Float> anglesByNode = new ObjectMap<>();
        ObjectMap<Integer, ArrayList<TechTreeNode>> nodesByDepth = new ObjectMap<>();
        int maxDepth = countTree(root, 0, weights);
        assignAngles(root, 0, -Mathf.PI * 1.5f, Mathf.PI2, weights, anglesByNode, nodesByDepth);
        spreadDepthAngles(nodesByDepth, anglesByNode);

        float[] radii = new float[maxDepth + 1];
        for(int depth = 1; depth <= maxDepth; depth++){
            int count = nodesByDepth.get(depth).size();
            float nodeSpacing = dialog.nodeSize + 12f;
            float circumferenceRadius = count * nodeSpacing / Mathf.PI2;
            float ringSpacing = dialog.nodeSize + 18f;
            radii[depth] = Math.max(radii[depth - 1] + ringSpacing, circumferenceRadius);
        }

        positionTree(root, 0, anglesByNode, radii);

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

    private void groupUnitFactories(TechTreeNode node){
        java.util.Arrays.sort(node.children, (first, second) ->
            Boolean.compare(isUnitConstructor(second), isUnitConstructor(first))
        );

        for(TechTreeNode child : node.children){
            groupUnitFactories(child);
        }
    }

    private boolean isUnitConstructor(TechTreeNode node){
        return node.node.content instanceof UnitFactory || node.node.content instanceof Reconstructor;
    }

    private int countTree(TechTreeNode node, int depth, ObjectMap<TechTreeNode, Integer> weights){
        int weight = 0;
        int maxDepth = depth;
        for(TechTreeNode child : node.children){
            maxDepth = Math.max(maxDepth, countTree(child, depth + 1, weights));
            weight += weights.get(child, 1);
        }
        weights.put(node, Math.max(weight, 1));
        return maxDepth;
    }

    private void assignAngles(TechTreeNode node, int depth, float startAngle, float angleSpan,
                              ObjectMap<TechTreeNode, Integer> weights,
                              ObjectMap<TechTreeNode, Float> anglesByNode,
                              ObjectMap<Integer, ArrayList<TechTreeNode>> nodesByDepth){
        float angle = (startAngle + angleSpan / 2f) % Mathf.PI2;
        if(angle < 0f) angle += Mathf.PI2;
        anglesByNode.put(node, angle);
        nodesByDepth.get(depth, ArrayList::new).add(node);

        float gap = Math.min(0.06f, angleSpan / Math.max(node.children.length * 3f, 1f));
        float availableSpan = Math.max(angleSpan - gap * node.children.length, 0f);
        int totalWeight = weights.get(node, 1);
        float cursor = startAngle;
        for(TechTreeNode child : node.children){
            float childSpan = availableSpan * weights.get(child, 1) / totalWeight;
            assignAngles(child, depth + 1, cursor, childSpan, weights, anglesByNode, nodesByDepth);
            cursor += childSpan + gap;
        }
    }

    private void spreadDepthAngles(ObjectMap<Integer, ArrayList<TechTreeNode>> nodesByDepth,
                                   ObjectMap<TechTreeNode, Float> anglesByNode){
        for(ArrayList<TechTreeNode> nodes : nodesByDepth.values()){
            nodes.sort((first, second) ->
                Float.compare(anglesByNode.get(first, 0f), anglesByNode.get(second, 0f))
            );

            float step = Mathf.PI2 / nodes.size();
            for(int i = 0; i < nodes.size(); i++){
                anglesByNode.put(nodes.get(i), -Mathf.PI * 0.5f + step * i);
            }
        }
    }

    private void positionTree(TechTreeNode node, int depth,
                              ObjectMap<TechTreeNode, Float> anglesByNode, float[] radii){
        float angle = anglesByNode.get(node, 0f);
        float radius = radii[depth];
        node.x = Mathf.cos(angle) * radius;
        node.y = Mathf.sin(angle) * radius;

        for(TechTreeNode child : node.children){
            positionTree(child, depth + 1, anglesByNode, radii);
        }
    }
}
