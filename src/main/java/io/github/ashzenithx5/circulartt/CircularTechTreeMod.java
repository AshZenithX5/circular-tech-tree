package io.github.ashzenithx5.circulartt;

import arc.Core;
import arc.Events;
import arc.graphics.g2d.Draw;
import arc.graphics.g2d.Lines;
import arc.math.Mathf;
import arc.scene.Group;
import arc.scene.event.Touchable;
import arc.scene.ui.layout.Scl;
import arc.struct.ObjectMap;
import mindustry.Vars;
import mindustry.content.TechTree.TechNode;
import mindustry.game.EventType.ClientLoadEvent;
import mindustry.game.EventType.ResearchEvent;
import mindustry.graphics.Pal;
import mindustry.mod.Mod;
import mindustry.type.Category;
import mindustry.type.SectorPreset;
import mindustry.type.UnitType;
import mindustry.ui.dialogs.ResearchDialog;
import mindustry.ui.dialogs.ResearchDialog.TechTreeNode;
import mindustry.world.Block;
import mindustry.world.blocks.units.Reconstructor;
import mindustry.world.blocks.units.UnitFactory;

import java.util.ArrayList;
import java.util.Arrays;

public class CircularTechTreeMod extends Mod{
    private final ObjectMap<TechTreeNode, TechTreeNode[]> treeLinks = new ObjectMap<>();
    private TechNode previousRoot;
    private TechTreeNode capturedRoot;
    private LinkRenderer linkRenderer;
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

        if(capturedRoot != root){
            groupUnitFactories(root);
            treeLinks.clear();
            captureLinks(root);
            capturedRoot = root;
            linkRenderer = new LinkRenderer(dialog);
        }

        ObjectMap<TechTreeNode, Integer> weights = new ObjectMap<>();
        ObjectMap<TechTreeNode, Float> anglesByNode = new ObjectMap<>();
        ObjectMap<Integer, ArrayList<TechTreeNode>> nodesByDepth = new ObjectMap<>();
        int maxDepth = countTree(root, 0, weights);
        assignAngles(root, 0, -Mathf.PI * 1.5f, Mathf.PI2, weights, anglesByNode, nodesByDepth);

        float[] radii = new float[maxDepth + 1];
        for(int depth = 1; depth <= maxDepth; depth++){
            int count = nodesByDepth.get(depth).size();
            float nodeSpacing = dialog.nodeSize + 32f;
            float circumferenceRadius = count * nodeSpacing / Mathf.PI2;
            float ringSpacing = dialog.nodeSize + 36f;
            radii[depth] = Math.max(radii[depth - 1] + ringSpacing, circumferenceRadius);
            spreadRing(nodesByDepth.get(depth), anglesByNode, radii[depth], nodeSpacing);
        }

        positionTree(root, 0, anglesByNode, radii);
        hideNativeLinks();
        if(linkRenderer.parent != dialog.view){
            dialog.view.addChildAt(0, linkRenderer);
        }

        float extent = radii[maxDepth] + dialog.nodeSize / 2f;
        dialog.bounds.set(-extent, -extent, extent * 2f, extent * 2f);

        if(!wasShown || rootChanged || layoutDirty){
            updateNodeState(root);
        }

        if(!wasShown || rootChanged){
            float availableWidth = Core.graphics.getWidth() * 0.9f;
            float availableHeight = Core.graphics.getHeight() * 0.84f;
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
        Arrays.sort(node.children, (first, second) ->
            Integer.compare(categoryRank(first), categoryRank(second))
        );

        for(TechTreeNode child : node.children){
            groupUnitFactories(child);
        }
    }

    private void captureLinks(TechTreeNode node){
        TechTreeNode[] children = node.children.clone();
        treeLinks.put(node, children);
        for(TechTreeNode child : children){
            captureLinks(child);
        }
    }

    private void hideNativeLinks(){
        for(TechTreeNode node : treeLinks.keys()){
            node.children = new TechTreeNode[0];
        }
    }

    private void updateNodeState(TechTreeNode node){
        boolean locked = node.node.content.locked();
        if(!locked && (node.parent == null || node.parent.visible)) node.visible = true;
        node.selectable = node.node.content.unlocked() ||
            !node.node.objectives.contains(objective -> !objective.complete());

        for(TechTreeNode child : treeLinks.get(node, new TechTreeNode[0])){
            child.visible = !locked && node.visible;
            updateNodeState(child);
        }
    }

    private boolean isUnitConstructor(TechTreeNode node){
        return node.node.content instanceof UnitFactory || node.node.content instanceof Reconstructor;
    }

    private int categoryRank(TechTreeNode node){
        if(node.node.content instanceof Block block){
            Category category = block.category;
            if(category == Category.distribution || category == Category.liquid) return 0;
            if(category == Category.production || category == Category.crafting) return 1;
            if(category == Category.power) return 2;
            if(category == Category.units) return 3;
            if(category == Category.turret || category == Category.defense) return 4;
            if(category == Category.logic) return 5;
            if(category == Category.effect) return 6;
        }else if(node.node.content instanceof UnitType){
            return 3;
        }else if(node.node.content instanceof SectorPreset){
            return 7;
        }
        return isUnitConstructor(node) ? 3 : 8;
    }

    private int countTree(TechTreeNode node, int depth, ObjectMap<TechTreeNode, Integer> weights){
        int weight = 0;
        int maxDepth = depth;
        for(TechTreeNode child : treeLinks.get(node, new TechTreeNode[0])){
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

        TechTreeNode[] children = treeLinks.get(node, new TechTreeNode[0]);
        float[] gaps = new float[children.length];
        float totalGap = 0f;
        for(int i = 0; i < children.length; i++){
            float gap = Math.min(0.025f, angleSpan / Math.max(children.length * 4f, 1f));
            if(i < children.length - 1 && categoryRank(children[i]) != categoryRank(children[i + 1])){
                gap += Math.min(0.24f, angleSpan / 12f);
            }
            gaps[i] = gap;
            totalGap += gap;
        }
        float availableSpan = Math.max(angleSpan - totalGap, 0f);
        int totalWeight = weights.get(node, 1);
        float cursor = startAngle;
        for(int i = 0; i < children.length; i++){
            TechTreeNode child = children[i];
            float childSpan = availableSpan * weights.get(child, 1) / totalWeight;
            assignAngles(child, depth + 1, cursor, childSpan, weights, anglesByNode, nodesByDepth);
            cursor += childSpan + gaps[i];
        }
    }

    private void spreadRing(ArrayList<TechTreeNode> nodes, ObjectMap<TechTreeNode, Float> anglesByNode,
                            float radius, float minimumSpacing){
        if(nodes.size() < 2) return;

        nodes.sort((first, second) ->
            Float.compare(anglesByNode.get(first, 0f), anglesByNode.get(second, 0f))
        );

        float minimumAngle = (float)(2d * Math.asin(Math.min(minimumSpacing / (2f * radius), 1f)));
        float remainingAngle = Math.max(Mathf.PI2 - minimumAngle * nodes.size(), 0f);
        float[] extraGaps = new float[nodes.size()];
        float totalExtra = 0f;

        for(int i = 0; i < nodes.size(); i++){
            float current = anglesByNode.get(nodes.get(i), 0f);
            float next = anglesByNode.get(nodes.get((i + 1) % nodes.size()), 0f);
            float gap = next - current;
            if(i == nodes.size() - 1) gap += Mathf.PI2;
            extraGaps[i] = Math.max(gap - minimumAngle, 0f);
            totalExtra += extraGaps[i];
        }

        float angle = anglesByNode.get(nodes.get(0), 0f);
        for(int i = 0; i < nodes.size(); i++){
            anglesByNode.put(nodes.get(i), angle % Mathf.PI2);
            float proportionalExtra = totalExtra > 0f ? extraGaps[i] / totalExtra * remainingAngle : remainingAngle / nodes.size();
            angle += minimumAngle + proportionalExtra;
        }
    }

    private void positionTree(TechTreeNode node, int depth,
                              ObjectMap<TechTreeNode, Float> anglesByNode, float[] radii){
        float angle = anglesByNode.get(node, 0f);
        float radius = radii[depth];
        node.x = Mathf.cos(angle) * radius;
        node.y = Mathf.sin(angle) * radius;

        for(TechTreeNode child : treeLinks.get(node, new TechTreeNode[0])){
            positionTree(child, depth + 1, anglesByNode, radii);
        }
    }

    private class LinkRenderer extends Group{
        private final ResearchDialog dialog;

        LinkRenderer(ResearchDialog dialog){
            this.dialog = dialog;
            touchable = Touchable.disabled;
        }

        @Override
        public void draw(){
            float offsetX = dialog.view.panX + dialog.view.getWidth() / 2f;
            float offsetY = dialog.view.panY + dialog.view.getHeight() / 2f;
            Draw.sort(true);

            for(TechTreeNode parent : dialog.nodes){
                if(!parent.visible) continue;

                for(TechTreeNode child : treeLinks.get(parent, new TechTreeNode[0])){
                    if(!child.visible) continue;

                    boolean locked = parent.node.content.locked() || child.node.content.locked();
                    Draw.z(locked ? 1f : 2f);
                    Lines.stroke(Scl.scl(2.5f), locked ? Pal.gray : Pal.accent);
                    Draw.alpha(parentAlpha);
                    Lines.line(
                        parent.x + offsetX, parent.y + offsetY,
                        child.x + offsetX, child.y + offsetY
                    );
                }
            }

            Draw.sort(false);
            Draw.reset();
        }
    }
}
