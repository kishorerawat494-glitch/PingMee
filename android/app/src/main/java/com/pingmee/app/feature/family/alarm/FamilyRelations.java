package com.pingmee.app.feature.family.alarm;

import android.content.Context;
import com.pingmee.app.R;
import com.pingmee.app.ui.AppLocale;

/** Rendering only. No relationship is inferred or inverted from a different member's labels. */
public final class FamilyRelations {
    private FamilyRelations() {}
    public static String label(Context context,String directional) {
        int id=switch(FamilyDeliveryPolicy.relation(directional)){
            case "father" -> R.string.pm_family_relation_father;
            case "mother" -> R.string.pm_family_relation_mother;
            case "son" -> R.string.pm_family_relation_son;
            case "daughter" -> R.string.pm_family_relation_daughter;
            case "brother" -> R.string.pm_family_relation_brother;
            case "sister" -> R.string.pm_family_relation_sister;
            case "spouse" -> R.string.pm_family_relation_spouse;
            case "parent" -> R.string.pm_family_relation_parent;
            case "child" -> R.string.pm_family_relation_child;
            case "sibling" -> R.string.pm_family_relation_sibling;
            default -> 0;
        };
        return id==0?"":AppLocale.context(context).getString(id);
    }
    public static String attribution(Context context,String name,String directional) {
        String relation=label(context,directional);
        String cleanName=name==null?"":name.trim();
        if(cleanName.isEmpty())return relation;
        return relation.isEmpty()?cleanName:cleanName+" · "+relation;
    }
    public static String spoken(Context context,String name,String directional,String title) {
        if(title==null||title.isBlank()||title.codePoints().anyMatch(Character::isISOControl))return "";
        String safeName=name==null?"":name.trim();
        if(safeName.isEmpty()||safeName.length()>120||safeName.codePoints().anyMatch(Character::isISOControl))
            return AppLocale.context(context).getString(R.string.pm_family_spoken_neutral,title);
        String relation=label(context,directional);
        if(!relation.isEmpty()&&"hi".equals(AppLocale.locale(context).getLanguage())){
            int regional=switch(FamilyDeliveryPolicy.relation(directional)){
                case "son" -> R.string.pm_family_spoken_son;
                case "daughter" -> R.string.pm_family_spoken_daughter;
                default -> 0;
            };
            if(regional!=0)return AppLocale.context(context).getString(regional,safeName,title);
        }
        return AppLocale.context(context).getString(R.string.pm_family_spoken_from,safeName,title);
    }
}
