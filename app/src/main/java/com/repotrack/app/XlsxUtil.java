package com.repotrack.app;

import org.json.JSONArray;
import org.json.JSONObject;
import org.w3c.dom.*;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

public class XlsxUtil {
    private static String norm(String s) {
        return s == null ? "" : s.trim().toUpperCase().replace("_"," ").replaceAll("\\s+"," ");
    }

    public static JSONArray importXlsx(File file) throws Exception {
        ZipFile zip = new ZipFile(file);
        List<String> shared = new ArrayList<>();
        ZipEntry ss = zip.getEntry("xl/sharedStrings.xml");
        if (ss != null) {
            Document d = doc(zip.getInputStream(ss));
            NodeList si = d.getElementsByTagName("si");
            for (int i=0;i<si.getLength();i++) {
                NodeList ts = ((Element)si.item(i)).getElementsByTagName("t");
                StringBuilder b=new StringBuilder();
                for(int j=0;j<ts.getLength();j++) b.append(ts.item(j).getTextContent());
                shared.add(b.toString());
            }
        }
        ZipEntry sheet = zip.getEntry("xl/worksheets/sheet1.xml");
        if (sheet == null) throw new IOException("First worksheet not found");
        Document d = doc(zip.getInputStream(sheet));
        NodeList rowNodes=d.getElementsByTagName("row");
        List<List<String>> all=new ArrayList<>();
        for(int i=0;i<rowNodes.getLength();i++){
            Element row=(Element)rowNodes.item(i);
            NodeList cells=row.getElementsByTagName("c");
            Map<Integer,String> vals=new HashMap<>();
            int max=-1;
            for(int j=0;j<cells.getLength();j++){
                Element c=(Element)cells.item(j);
                String ref=c.getAttribute("r");
                int col=colIndex(ref);
                String type=c.getAttribute("t");
                NodeList v=c.getElementsByTagName("v");
                String val="";
                if("inlineStr".equals(type)){
                    NodeList ts=c.getElementsByTagName("t");
                    for(int k=0;k<ts.getLength();k++) val+=ts.item(k).getTextContent();
                } else if(v.getLength()>0) {
                    val=v.item(0).getTextContent();
                    if("s".equals(type)){
                        try { val=shared.get(Integer.parseInt(val)); } catch(Exception ignored){}
                    }
                }
                vals.put(col,val); max=Math.max(max,col);
            }
            List<String> line=new ArrayList<>();
            for(int c=0;c<=max;c++) line.add(vals.getOrDefault(c,""));
            all.add(line);
        }
        zip.close();
        if(all.isEmpty()) return new JSONArray();

        List<String> headers=all.get(0);
        Map<String,Integer> idx=new HashMap<>();
        for(int i=0;i<headers.size();i++) idx.put(norm(headers.get(i)),i);

        String[] keys={"CUSTOME NAME","LOAN ACCOUNT NUMBER","LOAN AMOUNT","EMI AMOUNT","AMOUNT DUE","OUTSTANDING PRICIPAL","BUCKET",
                "PRODUCT","MODEL NAME","REGISTRATION NUMBER","CHASSIS NUMBER","ENGINE NUMBER","PORTFOLIO NAME",
                "MOBILE NUMBER","ADDRESS","REPOSSESSION STATUS","REPOSSESSION DATE","LAST FOLLOW UP DATA",
                "NEXT FOLLOW UP DATA","REMARKS","VEHICLE LOCATION"};

        String[] outKeys={"customer","loan","loanAmount","emiAmount","amountDue","pos","bucket","product","modelName","reg","chassis","engine",
                "portfolio","mobile","address","status","repoDate","lastFollow","nextFollow","remarks","location"};

        JSONArray out=new JSONArray();
        for(int r=1;r<all.size();r++){
            List<String> line=all.get(r);
            JSONObject o=new JSONObject();
            boolean has=false;
            for(int k=0;k<keys.length;k++){
                Integer ix=idx.get(norm(keys[k]));
                String v=(ix!=null && ix<line.size())?line.get(ix):"";
                o.put(outKeys[k],v);
                if(!v.isEmpty()) has=true;
            }
            if(has) out.put(o);
        }
        return out;
    }

    public static void exportXlsx(JSONArray data, File outFile) throws Exception {
        String[] headers={"CUSTOME NAME","LOAN ACCOUNT NUMBER","LOAN AMOUNT","EMI AMOUNT","AMOUNT DUE","OUTSTANDING PRICIPAL","BUCKET","PRODUCT ",
                "MODEL NAME","REGISTRATION NUMBER","CHASSIS NUMBER ","ENGINE NUMBER","PORTFOLIO NAME","MOBILE NUMBER","ADDRESS",
                "REPOSSESSION STATUS","REPOSSESSION DATE","LAST FOLLOW UP DATA","NEXT FOLLOW UP DATA","REMARKS","VEHICLE LOCATION"};
        String[] keys={"customer","loan","loanAmount","emiAmount","amountDue","pos","bucket","product","modelName","reg","chassis","engine","portfolio",
                "mobile","address","status","repoDate","lastFollow","nextFollow","remarks","location"};

        StringBuilder sheet=new StringBuilder();
        sheet.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
             .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
        sheet.append("<row r=\"1\">");
        for(int i=0;i<headers.length;i++) sheet.append(cell(i,1,headers[i],true));
        sheet.append("</row>");
        for(int r=0;r<data.length();r++){
            JSONObject o=data.getJSONObject(r);
            sheet.append("<row r=\"").append(r+2).append("\">");
            for(int c=0;c<keys.length;c++) sheet.append(cell(c,r+2,o.optString(keys[c],""),false));
            sheet.append("</row>");
        }
        sheet.append("</sheetData></worksheet>");

        String workbook="<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"+
                "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"RepoTrack Data\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>";
        String rels="<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"+
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>";
        String rootrels="<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"+
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>";
        String types="<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"+
                "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>";

        ZipOutputStream z=new ZipOutputStream(new FileOutputStream(outFile));
        put(z,"[Content_Types].xml",types);
        put(z,"_rels/.rels",rootrels);
        put(z,"xl/workbook.xml",workbook);
        put(z,"xl/_rels/workbook.xml.rels",rels);
        put(z,"xl/worksheets/sheet1.xml",sheet.toString());
        z.close();
    }

    private static String cell(int col,int row,String value,boolean header){
        String ref=colName(col)+(row);
        return "<c r=\""+ref+"\" t=\"inlineStr\"><is><t xml:space=\"preserve\">"+esc(value)+"</t></is></c>";
    }
    private static String colName(int n){String s=""; n++; while(n>0){int r=(n-1)%26;s=(char)('A'+r)+s;n=(n-1)/26;}return s;}
    private static String esc(String s){return s==null?"":s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&apos;");}
    private static void put(ZipOutputStream z,String name,String content)throws Exception{z.putNextEntry(new ZipEntry(name));z.write(content.getBytes(StandardCharsets.UTF_8));z.closeEntry();}
    private static int colIndex(String ref){int i=0; for(int k=0;k<ref.length()&&Character.isLetter(ref.charAt(k));k++) i=i*26+(Character.toUpperCase(ref.charAt(k))-'A'+1); return i-1;}
    private static Document doc(InputStream in)throws Exception{return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);}
}
